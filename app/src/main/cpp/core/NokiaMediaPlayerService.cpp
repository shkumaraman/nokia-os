#include "NokiaMediaPlayerService.hpp"
#include <algorithm>
#include <cctype>

namespace nokia {

namespace {

std::string toLowerAscii(std::string s) {
    for (char& ch : s) {
        ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    }
    return s;
}

bool endsWith(const std::string& s, const char* suffix) {
    std::string suf(suffix);
    if (s.size() < suf.size()) return false;
    return s.compare(s.size() - suf.size(), suf.size(), suf) == 0;
}

bool startsWith(const std::string& s, const char* prefix) {
    std::string pre(prefix);
    if (s.size() < pre.size()) return false;
    return s.compare(0, pre.size(), pre) == 0;
}

bool hasAnyExtension(const std::string& lowerName, std::initializer_list<const char*> exts) {
    for (const char* ext : exts) {
        if (endsWith(lowerName, ext)) return true;
    }
    return false;
}

} // namespace

uint64_t NokiaMediaPlayerService::monotonicNowMs(const NokiaHalDevice& hal) noexcept {
    return hal.timer.monotonic_ms ? hal.timer.monotonic_ms(hal.user_ctx) : 0ULL;
}

bool NokiaMediaPlayerService::isAudioFile(
    const std::string& name,
    const std::string& mimeType,
    const std::string& folder
) {
    const std::string lowerMime = toLowerAscii(mimeType);
    if (startsWith(lowerMime, "audio/")) return true;
    if (startsWith(lowerMime, "video/") || startsWith(lowerMime, "image/")) return false;
    const std::string lowerName = toLowerAscii(name);
    if (hasAnyExtension(lowerName, {".mp3", ".m4a", ".aac", ".amr", ".wav", ".ogg", ".flac", ".mid", ".midi", ".opus"})) {
        return true;
    }
    if (folder == "Music" || folder == "Recordings" || folder == "Tones") {
        if (hasAnyExtension(lowerName, {".txt", ".md", ".pdf", ".doc", ".docx", ".zip", ".jar", ".jad", ".mp4", ".3gp", ".mkv", ".webm", ".jpg", ".jpeg", ".png"})) {
            return false;
        }
        return lowerMime.empty() || lowerMime == "application/octet-stream";
    }
    return false;
}

bool NokiaMediaPlayerService::isVideoFile(
    const std::string& name,
    const std::string& mimeType,
    const std::string& folder
) {
    const std::string lowerMime = toLowerAscii(mimeType);
    if (startsWith(lowerMime, "video/")) return true;
    if (startsWith(lowerMime, "audio/") || startsWith(lowerMime, "image/")) return false;
    const std::string lowerName = toLowerAscii(name);
    if (hasAnyExtension(lowerName, {".mp4", ".3gp", ".3gpp", ".mkv", ".webm", ".mov", ".avi"})) {
        return true;
    }
    if (folder == "Videos") {
        if (hasAnyExtension(lowerName, {".txt", ".md", ".pdf", ".doc", ".docx", ".zip", ".jar", ".jad", ".mp3", ".m4a", ".wav", ".jpg", ".jpeg", ".png"})) {
            return false;
        }
        return lowerMime.empty() || lowerMime == "application/octet-stream";
    }
    return false;
}

NokiaMediaKind NokiaMediaPlayerService::classifyMediaKind(
    const std::string& name,
    const std::string& mimeType,
    const std::string& folder
) {
    if (isVideoFile(name, mimeType, folder)) return NOKIA_MEDIA_VIDEO;
    if (isAudioFile(name, mimeType, folder)) return NOKIA_MEDIA_AUDIO;
    return NOKIA_MEDIA_NONE;
}

uint64_t NokiaMediaPlayerService::clampSeekTarget(
    uint64_t baseMs,
    int64_t deltaMs,
    uint64_t durationMs
) noexcept {
    int64_t next = 0;
    if (deltaMs < 0) {
        const uint64_t mag = static_cast<uint64_t>(-(deltaMs + 1)) + 1ULL;
        next = (mag >= baseMs) ? 0 : static_cast<int64_t>(baseMs - mag);
    } else {
        const uint64_t mag = static_cast<uint64_t>(deltaMs);
        const uint64_t sum = (UINT64_MAX - baseMs < mag) ? UINT64_MAX : (baseMs + mag);
        if (durationMs > 0ULL && sum > durationMs) return durationMs;
        return sum;
    }
    const uint64_t result = static_cast<uint64_t>(std::max<int64_t>(0, next));
    if (durationMs > 0ULL && result > durationMs) return durationMs;
    return result;
}

uint8_t NokiaMediaPlayerService::clampVolume(int32_t percent) noexcept {
    return static_cast<uint8_t>(std::clamp(percent, 0, 100));
}

std::string NokiaMediaPlayerService::sanitizeDisplayText(const std::string& raw, size_t maxLen) {
    std::string out;
    out.reserve(std::min(raw.size(), maxLen));
    bool prevSpace = true;
    for (unsigned char ch : raw) {
        if (ch < 0x20 || ch == 0x7F) {
            if (!prevSpace && !out.empty()) {
                out.push_back(' ');
                prevSpace = true;
            }
            continue;
        }
        if (ch == ' ' && prevSpace) continue;
        out.push_back(static_cast<char>(ch));
        prevSpace = (ch == ' ');
        if (out.size() >= maxLen) break;
    }
    if (out.size() > maxLen) {
        size_t cut = maxLen;
        while (cut > 0 && (static_cast<unsigned char>(out[cut]) & 0xC0u) == 0x80u) {
            --cut;
        }
        out.resize(cut);
    } else if (out.size() == maxLen && !out.empty()) {
        // If we stopped immediately before a trailing continuation byte in raw, drop the incomplete lead byte sequence
        const size_t nextRawIdx = out.size();
        (void)nextRawIdx;
        size_t check = out.size();
        while (check > 0 && (static_cast<unsigned char>(out[check - 1]) & 0xC0u) == 0x80u) {
            --check;
        }
        if (check > 0) {
            const unsigned char lead = static_cast<unsigned char>(out[check - 1]);
            const size_t expectedLen =
                (lead < 0x80u) ? 1u :
                ((lead & 0xE0u) == 0xC0u) ? 2u :
                ((lead & 0xF0u) == 0xE0u) ? 3u :
                ((lead & 0xF8u) == 0xF0u) ? 4u : 1u;
            if ((out.size() - (check - 1)) < expectedLen) {
                out.resize(check - 1);
            }
        }
    }
    while (!out.empty() && out.back() == ' ') out.pop_back();
    return out;
}

uint64_t NokiaMediaPlayerService::seekDeltaForKey(bool isForward, bool isRepeat) noexcept {
    (void)isForward;
    return isRepeat ? kSeekStepHoldRepeatMs : kSeekStepTapMs;
}

// ============================================================================
// Audio / Music Player
// ============================================================================

void NokiaMediaPlayerService::setAudioPlaylist(const std::vector<NokiaMediaTrack>& tracks) {
    const int64_t prevId = music_.activeFileId;
    music_.playlist.clear();
    music_.playlist.reserve(tracks.size());
    for (const auto& t : tracks) {
        if (t.name.empty() && t.path.empty()) continue;
        NokiaMediaTrack clean = t;
        clean.name = sanitizeDisplayText(t.name, 72);
        clean.sizeKb = std::max<int32_t>(0, t.sizeKb);
        clean.kind = NOKIA_MEDIA_AUDIO;
        music_.playlist.push_back(std::move(clean));
    }
    if (music_.playlist.empty()) {
        music_.currentIndex = 0;
        return;
    }
    if (prevId > 0) {
        for (size_t i = 0; i < music_.playlist.size(); ++i) {
            if (music_.playlist[i].id == prevId) {
                music_.currentIndex = static_cast<int32_t>(i);
                return;
            }
        }
    }
    music_.currentIndex = std::clamp(
        music_.currentIndex,
        0,
        static_cast<int32_t>(music_.playlist.size()) - 1
    );
}

int32_t NokiaMediaPlayerService::musicTrackCount() const noexcept {
    return static_cast<int32_t>(music_.playlist.size());
}

NokiaMediaTrack NokiaMediaPlayerService::currentAudioTrack() const {
    if (music_.playlist.empty()) return {};
    const int32_t idx = std::clamp(
        music_.currentIndex,
        0,
        static_cast<int32_t>(music_.playlist.size()) - 1
    );
    return music_.playlist[static_cast<size_t>(idx)];
}

bool NokiaMediaPlayerService::openAudio(
    const NokiaHalDevice& hal,
    int64_t fileId,
    const std::string& path,
    const std::string& name,
    int32_t indexInList
) {
    music_.activeFileId = fileId;
    if (!music_.playlist.empty()) {
        music_.currentIndex = std::clamp(
            indexInList,
            0,
            static_cast<int32_t>(music_.playlist.size()) - 1
        );
    } else {
        music_.currentIndex = std::max<int32_t>(0, indexInList);
    }
    music_.positionMs = 0ULL;
    music_.durationMs = 0ULL;
    lastMusicSeekAtMs_ = 0ULL;
    if (path.empty()) {
        music_.playState = NOKIA_MEDIA_ERROR;
        music_.lastError = "File has no local audio data";
        return false;
    }
    if (hal.media.open && !hal.media.open(hal.user_ctx, path.c_str(), NOKIA_MEDIA_AUDIO)) {
        music_.playState = NOKIA_MEDIA_ERROR;
        music_.lastError = "Cannot open audio file";
        return false;
    }
    if (hal.media.set_volume) {
        hal.media.set_volume(hal.user_ctx, music_.volumePercent);
    }
    if (hal.media.set_muted) {
        hal.media.set_muted(hal.user_ctx, false);
    }
    activeKind_ = NOKIA_MEDIA_AUDIO;
    music_.playState = NOKIA_MEDIA_STOPPED;
    music_.lastError.clear();
    (void)name;
    return true;
}

bool NokiaMediaPlayerService::playAudio(const NokiaHalDevice& hal) {
    if (activeKind_ != NOKIA_MEDIA_AUDIO || music_.playState == NOKIA_MEDIA_ERROR) {
        return false;
    }
    if (hal.media.play && !hal.media.play(hal.user_ctx)) {
        music_.playState = NOKIA_MEDIA_ERROR;
        music_.lastError = "Audio playback failed";
        return false;
    }
    music_.playState = NOKIA_MEDIA_PLAYING;
    music_.lastError.clear();
    return true;
}

bool NokiaMediaPlayerService::pauseAudio(const NokiaHalDevice& hal) {
    if (music_.playState != NOKIA_MEDIA_PLAYING) return false;
    if (activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.pause) {
        hal.media.pause(hal.user_ctx);
    }
    music_.playState = NOKIA_MEDIA_PAUSED;
    return true;
}

void NokiaMediaPlayerService::stopAudio(const NokiaHalDevice& hal) {
    if (activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.stop) {
        hal.media.stop(hal.user_ctx);
    }
    music_.playState = NOKIA_MEDIA_STOPPED;
    music_.positionMs = 0ULL;
    music_.lastError.clear();
    lastMusicSeekAtMs_ = 0ULL;
}

uint64_t NokiaMediaPlayerService::seekAudioBy(const NokiaHalDevice& hal, int64_t deltaMs) {
    const uint64_t now = monotonicNowMs(hal);
    const bool useAccum = (lastMusicSeekAtMs_ > 0ULL && now >= lastMusicSeekAtMs_ &&
                           (now - lastMusicSeekAtMs_) < kRapidSeekWindowMs);
    uint64_t base = music_.positionMs;
    if (!useAccum && activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.get_position_ms) {
        const uint64_t halPos = hal.media.get_position_ms(hal.user_ctx);
        if (halPos > 0ULL || base == 0ULL) {
            base = halPos;
        }
    }
    const uint64_t dur = (music_.durationMs > 0ULL)
        ? music_.durationMs
        : ((activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.get_duration_ms)
               ? hal.media.get_duration_ms(hal.user_ctx)
               : 0ULL);
    const uint64_t target = clampSeekTarget(base, deltaMs, dur);
    music_.positionMs = target;
    lastMusicSeekAtMs_ = now;
    if (activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.seek_ms) {
        hal.media.seek_ms(hal.user_ctx, target);
    }
    return target;
}

uint64_t NokiaMediaPlayerService::seekAudioTo(const NokiaHalDevice& hal, uint64_t positionMs) {
    const uint64_t dur = music_.durationMs;
    const uint64_t target = (dur > 0ULL && positionMs > dur) ? dur : positionMs;
    music_.positionMs = target;
    lastMusicSeekAtMs_ = monotonicNowMs(hal);
    if (activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.seek_ms) {
        hal.media.seek_ms(hal.user_ctx, target);
    }
    return target;
}

int32_t NokiaMediaPlayerService::selectAudioTrack(int32_t index) {
    if (music_.playlist.empty()) {
        music_.currentIndex = 0;
        music_.activeFileId = 0;
        return -1;
    }
    const int32_t count = static_cast<int32_t>(music_.playlist.size());
    music_.currentIndex = std::clamp(index, 0, count - 1);
    music_.activeFileId = music_.playlist[static_cast<size_t>(music_.currentIndex)].id;
    music_.positionMs = 0ULL;
    music_.durationMs = 0ULL;
    music_.lastError.clear();
    return music_.currentIndex;
}

int32_t NokiaMediaPlayerService::stepAudioTrack(int32_t delta) {
    if (music_.playlist.empty()) {
        music_.currentIndex = 0;
        return -1;
    }
    const int32_t count = static_cast<int32_t>(music_.playlist.size());
    int32_t next = (music_.currentIndex + delta) % count;
    if (next < 0) next += count;
    music_.currentIndex = next;
    music_.activeFileId = music_.playlist[static_cast<size_t>(next)].id;
    music_.positionMs = 0ULL;
    music_.durationMs = 0ULL;
    music_.lastError.clear();
    return next;
}

int32_t NokiaMediaPlayerService::nextIndexOnAudioComplete(uint64_t randomSeed) {
    if (music_.playlist.empty()) {
        music_.playState = NOKIA_MEDIA_STOPPED;
        music_.positionMs = 0ULL;
        return -1;
    }
    const int32_t count = static_cast<int32_t>(music_.playlist.size());
    const int32_t cur = std::clamp(music_.currentIndex, 0, count - 1);
    if (music_.repeatMode == 2) {
        music_.currentIndex = cur;
        music_.activeFileId = music_.playlist[static_cast<size_t>(cur)].id;
        music_.positionMs = 0ULL;
        return cur;
    }
    if (music_.shuffleOn && count > 1) {
        int32_t offset = 1 + static_cast<int32_t>(randomSeed % static_cast<uint64_t>(count - 1));
        const int32_t next = (cur + offset) % count;
        music_.currentIndex = next;
        music_.activeFileId = music_.playlist[static_cast<size_t>(next)].id;
        music_.positionMs = 0ULL;
        return next;
    }
    if (cur + 1 < count) {
        const int32_t next = cur + 1;
        music_.currentIndex = next;
        music_.activeFileId = music_.playlist[static_cast<size_t>(next)].id;
        music_.positionMs = 0ULL;
        return next;
    }
    if (music_.repeatMode == 1 || music_.repeatOn) {
        music_.currentIndex = 0;
        music_.activeFileId = music_.playlist[0].id;
        music_.positionMs = 0ULL;
        return 0;
    }
    music_.playState = NOKIA_MEDIA_STOPPED;
    music_.positionMs = 0ULL;
    return -1;
}

uint8_t NokiaMediaPlayerService::setAudioVolume(const NokiaHalDevice& hal, int32_t percent) {
    music_.volumePercent = clampVolume(percent);
    if (activeKind_ == NOKIA_MEDIA_AUDIO && hal.media.set_volume) {
        hal.media.set_volume(hal.user_ctx, music_.volumePercent);
    }
    return music_.volumePercent;
}

uint8_t NokiaMediaPlayerService::adjustAudioVolume(const NokiaHalDevice& hal, int32_t delta) {
    return setAudioVolume(hal, static_cast<int32_t>(music_.volumePercent) + delta);
}

void NokiaMediaPlayerService::setRepeat(bool enabled) noexcept {
    setRepeatMode(enabled ? 1 : 0);
}

bool NokiaMediaPlayerService::toggleRepeat() noexcept {
    setRepeatMode((music_.repeatMode == 0 && !music_.repeatOn) ? 1 : 0);
    return music_.repeatOn;
}

void NokiaMediaPlayerService::setRepeatMode(int32_t mode) noexcept {
    const int32_t normalized = (mode < 0 || mode > 2) ? 0 : mode;
    music_.repeatMode = normalized;
    music_.repeatOn = (normalized != 0);
}

int32_t NokiaMediaPlayerService::cycleRepeatMode() noexcept {
    setRepeatMode((music_.repeatMode + 1) % 3);
    return music_.repeatMode;
}

void NokiaMediaPlayerService::setShuffle(bool enabled) noexcept {
    music_.shuffleOn = enabled;
}

bool NokiaMediaPlayerService::toggleShuffle() noexcept {
    music_.shuffleOn = !music_.shuffleOn;
    return music_.shuffleOn;
}

void NokiaMediaPlayerService::syncAudioState(
    NokiaMediaState state,
    uint64_t positionMs,
    uint64_t durationMs,
    const std::string& error
) {
    music_.playState = state;
    music_.positionMs = positionMs;
    if (durationMs > 0ULL) {
        music_.durationMs = durationMs;
    }
    if (state == NOKIA_MEDIA_ERROR) {
        music_.lastError = sanitizeDisplayText(error, 72);
    } else if (state == NOKIA_MEDIA_PLAYING || state == NOKIA_MEDIA_STOPPED) {
        music_.lastError.clear();
    }
}

MediaKeyAction NokiaMediaPlayerService::handleMusicKey(
    NokiaKeyCode code,
    bool isLongPress,
    bool isRepeat
) noexcept {
    if (isLongPress) {
        (void)isRepeat;
        switch (code) {
            case NOKIA_KEY_LEFT: return MediaKeyAction::SEEK_BACK;
            case NOKIA_KEY_RIGHT: return MediaKeyAction::SEEK_FORWARD;
            case NOKIA_KEY_UP: return MediaKeyAction::VOLUME_UP;
            case NOKIA_KEY_DOWN: return MediaKeyAction::VOLUME_DOWN;
            default: return MediaKeyAction::NONE;
        }
    }
    switch (code) {
        case NOKIA_KEY_SELECT: return MediaKeyAction::TOGGLE_PLAY_PAUSE;
        case NOKIA_KEY_SOFT_LEFT: return MediaKeyAction::OPEN_OPTIONS;
        case NOKIA_KEY_SOFT_RIGHT: return MediaKeyAction::BACK;
        case NOKIA_KEY_LEFT: return MediaKeyAction::PREV_ITEM;
        case NOKIA_KEY_RIGHT: return MediaKeyAction::NEXT_ITEM;
        case NOKIA_KEY_UP: return MediaKeyAction::VOLUME_UP;
        case NOKIA_KEY_DOWN: return MediaKeyAction::VOLUME_DOWN;
        case NOKIA_KEY_NUM_4: return MediaKeyAction::SEEK_BACK;
        case NOKIA_KEY_NUM_6: return MediaKeyAction::SEEK_FORWARD;
        case NOKIA_KEY_STAR: return MediaKeyAction::TOGGLE_REPEAT;
        case NOKIA_KEY_HASH: return MediaKeyAction::TOGGLE_SHUFFLE;
        default: return MediaKeyAction::NONE;
    }
}

// ============================================================================
// Video Player
// ============================================================================

void NokiaMediaPlayerService::setVideoPlaylist(const std::vector<NokiaMediaTrack>& tracks) {
    const int64_t prevId = video_.activeFileId;
    video_.playlist.clear();
    video_.playlist.reserve(tracks.size());
    for (const auto& t : tracks) {
        if (t.name.empty() && t.path.empty()) continue;
        NokiaMediaTrack clean = t;
        clean.name = sanitizeDisplayText(t.name, 72);
        clean.sizeKb = std::max<int32_t>(0, t.sizeKb);
        clean.kind = NOKIA_MEDIA_VIDEO;
        video_.playlist.push_back(std::move(clean));
    }
    if (video_.playlist.empty()) {
        video_.currentIndex = 0;
        return;
    }
    if (prevId > 0) {
        for (size_t i = 0; i < video_.playlist.size(); ++i) {
            if (video_.playlist[i].id == prevId) {
                video_.currentIndex = static_cast<int32_t>(i);
                return;
            }
        }
    }
    video_.currentIndex = std::clamp(
        video_.currentIndex,
        0,
        static_cast<int32_t>(video_.playlist.size()) - 1
    );
}

int32_t NokiaMediaPlayerService::videoTrackCount() const noexcept {
    return static_cast<int32_t>(video_.playlist.size());
}

NokiaMediaTrack NokiaMediaPlayerService::currentVideoTrack() const {
    if (video_.playlist.empty()) return {};
    const int32_t idx = std::clamp(
        video_.currentIndex,
        0,
        static_cast<int32_t>(video_.playlist.size()) - 1
    );
    return video_.playlist[static_cast<size_t>(idx)];
}

bool NokiaMediaPlayerService::openVideo(
    const NokiaHalDevice& hal,
    int64_t fileId,
    const std::string& path,
    const std::string& name,
    int32_t indexInList
) {
    video_.activeFileId = fileId;
    if (!video_.playlist.empty()) {
        video_.currentIndex = std::clamp(
            indexInList,
            0,
            static_cast<int32_t>(video_.playlist.size()) - 1
        );
    } else {
        video_.currentIndex = std::max<int32_t>(0, indexInList);
    }
    video_.positionMs = 0ULL;
    video_.durationMs = 0ULL;
    lastVideoSeekAtMs_ = 0ULL;
    if (path.empty()) {
        video_.playState = NOKIA_MEDIA_ERROR;
        video_.lastError = "Video file missing or empty";
        return false;
    }
    if (hal.media.open && !hal.media.open(hal.user_ctx, path.c_str(), NOKIA_MEDIA_VIDEO)) {
        video_.playState = NOKIA_MEDIA_ERROR;
        video_.lastError = "Cannot open video file";
        return false;
    }
    if (hal.media.set_volume) {
        hal.media.set_volume(hal.user_ctx, video_.volumePercent);
    }
    if (hal.media.set_muted) {
        hal.media.set_muted(hal.user_ctx, video_.muted);
    }
    activeKind_ = NOKIA_MEDIA_VIDEO;
    video_.playState = NOKIA_MEDIA_STOPPED;
    video_.lastError.clear();
    (void)name;
    return true;
}

bool NokiaMediaPlayerService::playVideo(const NokiaHalDevice& hal) {
    if (activeKind_ != NOKIA_MEDIA_VIDEO || video_.playState == NOKIA_MEDIA_ERROR) {
        return false;
    }
    if (hal.media.play && !hal.media.play(hal.user_ctx)) {
        video_.playState = NOKIA_MEDIA_ERROR;
        video_.lastError = "Video playback failed";
        return false;
    }
    video_.playState = NOKIA_MEDIA_PLAYING;
    video_.lastError.clear();
    return true;
}

bool NokiaMediaPlayerService::pauseVideo(const NokiaHalDevice& hal) {
    if (video_.playState != NOKIA_MEDIA_PLAYING) return false;
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.pause) {
        hal.media.pause(hal.user_ctx);
    }
    video_.playState = NOKIA_MEDIA_PAUSED;
    return true;
}

void NokiaMediaPlayerService::stopVideo(const NokiaHalDevice& hal) {
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.stop) {
        hal.media.stop(hal.user_ctx);
    }
    video_.playState = NOKIA_MEDIA_STOPPED;
    video_.positionMs = 0ULL;
    video_.lastError.clear();
    lastVideoSeekAtMs_ = 0ULL;
}

uint64_t NokiaMediaPlayerService::seekVideoBy(const NokiaHalDevice& hal, int64_t deltaMs) {
    const uint64_t now = monotonicNowMs(hal);
    const bool useAccum = (lastVideoSeekAtMs_ > 0ULL && now >= lastVideoSeekAtMs_ &&
                           (now - lastVideoSeekAtMs_) < kRapidSeekWindowMs);
    uint64_t base = video_.positionMs;
    if (!useAccum && activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.get_position_ms) {
        const uint64_t halPos = hal.media.get_position_ms(hal.user_ctx);
        if (halPos > 0ULL || base == 0ULL) {
            base = halPos;
        }
    }
    const uint64_t dur = (video_.durationMs > 0ULL)
        ? video_.durationMs
        : ((activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.get_duration_ms)
               ? hal.media.get_duration_ms(hal.user_ctx)
               : 0ULL);
    const uint64_t target = clampSeekTarget(base, deltaMs, dur);
    video_.positionMs = target;
    lastVideoSeekAtMs_ = now;
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.seek_ms) {
        hal.media.seek_ms(hal.user_ctx, target);
    }
    return target;
}

uint64_t NokiaMediaPlayerService::seekVideoTo(const NokiaHalDevice& hal, uint64_t positionMs) {
    const uint64_t dur = video_.durationMs;
    const uint64_t target = (dur > 0ULL && positionMs > dur) ? dur : positionMs;
    video_.positionMs = target;
    lastVideoSeekAtMs_ = monotonicNowMs(hal);
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.seek_ms) {
        hal.media.seek_ms(hal.user_ctx, target);
    }
    return target;
}

int32_t NokiaMediaPlayerService::stepVideo(int32_t delta) {
    if (video_.playlist.empty()) {
        video_.currentIndex = 0;
        return -1;
    }
    const int32_t count = static_cast<int32_t>(video_.playlist.size());
    int32_t next = (video_.currentIndex + delta) % count;
    if (next < 0) next += count;
    video_.currentIndex = next;
    video_.activeFileId = video_.playlist[static_cast<size_t>(next)].id;
    video_.positionMs = 0ULL;
    video_.durationMs = 0ULL;
    video_.lastError.clear();
    return next;
}

uint8_t NokiaMediaPlayerService::setVideoVolume(const NokiaHalDevice& hal, int32_t percent) {
    video_.volumePercent = clampVolume(percent);
    if (video_.volumePercent > 0) {
        video_.muted = false;
    }
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.set_volume) {
        hal.media.set_volume(hal.user_ctx, video_.volumePercent);
    }
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.set_muted && video_.volumePercent > 0) {
        hal.media.set_muted(hal.user_ctx, false);
    }
    return video_.volumePercent;
}

uint8_t NokiaMediaPlayerService::adjustVideoVolume(const NokiaHalDevice& hal, int32_t delta) {
    return setVideoVolume(hal, static_cast<int32_t>(video_.volumePercent) + delta);
}

void NokiaMediaPlayerService::setVideoMuted(const NokiaHalDevice& hal, bool muted) {
    video_.muted = muted;
    if (activeKind_ == NOKIA_MEDIA_VIDEO && hal.media.set_muted) {
        hal.media.set_muted(hal.user_ctx, muted);
    }
}

bool NokiaMediaPlayerService::toggleVideoMute(const NokiaHalDevice& hal) {
    setVideoMuted(hal, !video_.muted);
    return video_.muted;
}

void NokiaMediaPlayerService::syncVideoState(
    NokiaMediaState state,
    uint64_t positionMs,
    uint64_t durationMs,
    const std::string& error
) {
    video_.playState = state;
    video_.positionMs = positionMs;
    if (durationMs > 0ULL) {
        video_.durationMs = durationMs;
    }
    if (state == NOKIA_MEDIA_ERROR) {
        video_.lastError = sanitizeDisplayText(error, 72);
    } else if (state == NOKIA_MEDIA_PLAYING || state == NOKIA_MEDIA_STOPPED) {
        video_.lastError.clear();
    }
}

MediaKeyAction NokiaMediaPlayerService::handleVideoKey(
    NokiaKeyCode code,
    bool isLongPress,
    bool isRepeat
) noexcept {
    if (isLongPress) {
        (void)isRepeat;
        switch (code) {
            case NOKIA_KEY_LEFT: return MediaKeyAction::SEEK_BACK;
            case NOKIA_KEY_RIGHT: return MediaKeyAction::SEEK_FORWARD;
            case NOKIA_KEY_UP: return MediaKeyAction::VOLUME_UP;
            case NOKIA_KEY_DOWN: return MediaKeyAction::VOLUME_DOWN;
            default: return MediaKeyAction::NONE;
        }
    }
    switch (code) {
        case NOKIA_KEY_SELECT: return MediaKeyAction::TOGGLE_PLAY_PAUSE;
        case NOKIA_KEY_SOFT_LEFT: return MediaKeyAction::OPEN_OPTIONS;
        case NOKIA_KEY_SOFT_RIGHT: return MediaKeyAction::BACK;
        case NOKIA_KEY_LEFT: return MediaKeyAction::PREV_ITEM;
        case NOKIA_KEY_RIGHT: return MediaKeyAction::NEXT_ITEM;
        case NOKIA_KEY_NUM_4: return MediaKeyAction::SEEK_BACK;
        case NOKIA_KEY_NUM_6: return MediaKeyAction::SEEK_FORWARD;
        case NOKIA_KEY_UP: return MediaKeyAction::VOLUME_UP;
        case NOKIA_KEY_DOWN: return MediaKeyAction::VOLUME_DOWN;
        case NOKIA_KEY_STAR: return MediaKeyAction::TOGGLE_MUTE;
        case NOKIA_KEY_HASH: return MediaKeyAction::RESTART;
        default: return MediaKeyAction::NONE;
    }
}

} // namespace nokia
