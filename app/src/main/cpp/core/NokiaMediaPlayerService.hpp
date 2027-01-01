#ifndef NOKIA_MEDIA_PLAYER_SERVICE_HPP
#define NOKIA_MEDIA_PLAYER_SERVICE_HPP

#include "../hal/nokia_hal.h"
#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class MediaKeyAction : int32_t {
    NONE = 0,
    TOGGLE_PLAY_PAUSE = 1,
    STOP = 2,
    NEXT_ITEM = 3,
    PREV_ITEM = 4,
    SEEK_BACK = 5,
    SEEK_FORWARD = 6,
    VOLUME_UP = 7,
    VOLUME_DOWN = 8,
    TOGGLE_MUTE = 9,
    TOGGLE_REPEAT = 10,
    TOGGLE_SHUFFLE = 11,
    RESTART = 12,
    OPEN_OPTIONS = 13,
    BACK = 14
};

struct NokiaMediaTrack {
    int64_t id = 0;
    std::string name;
    std::string path;
    std::string mimeType;
    int32_t sizeKb = 0;
    NokiaMediaKind kind = NOKIA_MEDIA_NONE;
};

struct NokiaMusicPlayerState {
    std::vector<NokiaMediaTrack> playlist{};
    int32_t currentIndex = 0;
    int64_t activeFileId = 0;
    NokiaMediaState playState = NOKIA_MEDIA_IDLE;
    uint64_t positionMs = 0ULL;
    uint64_t durationMs = 0ULL;
    uint8_t volumePercent = 80;
    bool repeatOn = false;
    int32_t repeatMode = 0; // 0=Off, 1=All, 2=One
    bool shuffleOn = false;
    std::string lastError{};
};

struct NokiaVideoPlayerState {
    std::vector<NokiaMediaTrack> playlist{};
    int32_t currentIndex = 0;
    int64_t activeFileId = 0;
    NokiaMediaState playState = NOKIA_MEDIA_IDLE;
    uint64_t positionMs = 0ULL;
    uint64_t durationMs = 0ULL;
    uint8_t volumePercent = 85;
    bool muted = false;
    std::string lastError{};
};

/**
 * Pure C++20 Nokia S40 OS Music & Video Player Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or OS-specific headers.
 * Owns playlist management, playback state machine, repeat/shuffle policy,
 * volume/mute clamping, rapid hold-seek accumulation, media classification,
 * and hardware keypad bindings. Actual audio/video decoding delegates strictly
 * through NokiaHalMediaOps (Android MediaPlayer/TextureView host or Linux
 * FFmpeg/GStreamer/ALSA BSP backend).
 */
class NokiaMediaPlayerService {
public:
    static constexpr uint64_t kSeekStepTapMs = 5000ULL;
    static constexpr uint64_t kSeekStepHoldRepeatMs = 3000ULL;
    static constexpr uint64_t kRapidSeekWindowMs = 700ULL;
    static constexpr int32_t kVolumeStepTap = 10;
    static constexpr int32_t kVolumeStepHold = 5;

    // --- Media classification & helpers (portable across Android & Linux) ---
    [[nodiscard]] static bool isAudioFile(
        const std::string& name,
        const std::string& mimeType,
        const std::string& folder
    );
    [[nodiscard]] static bool isVideoFile(
        const std::string& name,
        const std::string& mimeType,
        const std::string& folder
    );
    [[nodiscard]] static NokiaMediaKind classifyMediaKind(
        const std::string& name,
        const std::string& mimeType,
        const std::string& folder
    );
    [[nodiscard]] static uint64_t clampSeekTarget(
        uint64_t baseMs,
        int64_t deltaMs,
        uint64_t durationMs
    ) noexcept;
    [[nodiscard]] static uint8_t clampVolume(int32_t percent) noexcept;
    [[nodiscard]] static std::string sanitizeDisplayText(const std::string& raw, size_t maxLen = 72);

    // --- Audio / Music Player ---
    void setAudioPlaylist(const std::vector<NokiaMediaTrack>& tracks);
    [[nodiscard]] const NokiaMusicPlayerState& musicState() const noexcept { return music_; }
    [[nodiscard]] int32_t musicTrackCount() const noexcept;
    [[nodiscard]] NokiaMediaTrack currentAudioTrack() const;

    bool openAudio(
        const NokiaHalDevice& hal,
        int64_t fileId,
        const std::string& path,
        const std::string& name,
        int32_t indexInList
    );
    bool playAudio(const NokiaHalDevice& hal);
    bool pauseAudio(const NokiaHalDevice& hal);
    void stopAudio(const NokiaHalDevice& hal);
    uint64_t seekAudioBy(const NokiaHalDevice& hal, int64_t deltaMs);
    uint64_t seekAudioTo(const NokiaHalDevice& hal, uint64_t positionMs);
    int32_t selectAudioTrack(int32_t index);
    int32_t stepAudioTrack(int32_t delta);
    /** Returns index of next track to start, or -1 if playback should stop at end of list. */
    int32_t nextIndexOnAudioComplete(uint64_t randomSeed);
    uint8_t setAudioVolume(const NokiaHalDevice& hal, int32_t percent);
    uint8_t adjustAudioVolume(const NokiaHalDevice& hal, int32_t delta);
    void setRepeat(bool enabled) noexcept;
    bool toggleRepeat() noexcept;
    void setRepeatMode(int32_t mode) noexcept;
    int32_t cycleRepeatMode() noexcept;
    [[nodiscard]] int32_t repeatMode() const noexcept { return music_.repeatMode; }
    void setShuffle(bool enabled) noexcept;
    bool toggleShuffle() noexcept;
    void syncAudioState(
        NokiaMediaState state,
        uint64_t positionMs,
        uint64_t durationMs,
        const std::string& error = ""
    );
    [[nodiscard]] static MediaKeyAction handleMusicKey(
        NokiaKeyCode code,
        bool isLongPress,
        bool isRepeat
    ) noexcept;

    // --- Video Player ---
    void setVideoPlaylist(const std::vector<NokiaMediaTrack>& tracks);
    [[nodiscard]] const NokiaVideoPlayerState& videoState() const noexcept { return video_; }
    [[nodiscard]] int32_t videoTrackCount() const noexcept;
    [[nodiscard]] NokiaMediaTrack currentVideoTrack() const;

    bool openVideo(
        const NokiaHalDevice& hal,
        int64_t fileId,
        const std::string& path,
        const std::string& name,
        int32_t indexInList
    );
    bool playVideo(const NokiaHalDevice& hal);
    bool pauseVideo(const NokiaHalDevice& hal);
    void stopVideo(const NokiaHalDevice& hal);
    uint64_t seekVideoBy(const NokiaHalDevice& hal, int64_t deltaMs);
    uint64_t seekVideoTo(const NokiaHalDevice& hal, uint64_t positionMs);
    int32_t stepVideo(int32_t delta);
    uint8_t setVideoVolume(const NokiaHalDevice& hal, int32_t percent);
    uint8_t adjustVideoVolume(const NokiaHalDevice& hal, int32_t delta);
    void setVideoMuted(const NokiaHalDevice& hal, bool muted);
    bool toggleVideoMute(const NokiaHalDevice& hal);
    void syncVideoState(
        NokiaMediaState state,
        uint64_t positionMs,
        uint64_t durationMs,
        const std::string& error = ""
    );
    [[nodiscard]] static MediaKeyAction handleVideoKey(
        NokiaKeyCode code,
        bool isLongPress,
        bool isRepeat
    ) noexcept;

    // --- Active HAL kind helper ---
    [[nodiscard]] NokiaMediaKind activeKind() const noexcept { return activeKind_; }
    [[nodiscard]] static uint64_t seekDeltaForKey(bool isForward, bool isRepeat) noexcept;

private:
    static uint64_t monotonicNowMs(const NokiaHalDevice& hal) noexcept;

    NokiaMusicPlayerState music_{};
    NokiaVideoPlayerState video_{};
    NokiaMediaKind activeKind_ = NOKIA_MEDIA_NONE;
    uint64_t lastMusicSeekAtMs_ = 0ULL;
    uint64_t lastVideoSeekAtMs_ = 0ULL;
};

} // namespace nokia

#endif // NOKIA_MEDIA_PLAYER_SERVICE_HPP
