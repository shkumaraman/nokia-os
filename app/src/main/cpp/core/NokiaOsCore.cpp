#include "NokiaOsCore.hpp"
#include "NokiaGpuEngine.hpp"
#include "NokiaImageCodec.hpp"
#include "NokiaOsRuntime.hpp"
#include <algorithm>
#include <span>
#include <sstream>

namespace nokia {

namespace {
constexpr uint32_t packRgba(uint8_t r, uint8_t g, uint8_t b, uint8_t a = 255) noexcept {
    // Little-endian RGBA8888 byte order [R, G, B, A]
    return static_cast<uint32_t>(r) |
           (static_cast<uint32_t>(g) << 8) |
           (static_cast<uint32_t>(b) << 16) |
           (static_cast<uint32_t>(a) << 24);
}

inline void fillRect(
    std::span<uint32_t> buf,
    int32_t stride,
    int32_t maxW,
    int32_t maxH,
    int32_t x,
    int32_t y,
    int32_t w,
    int32_t h,
    uint32_t color
) {
    const int32_t x0 = std::max(0, x);
    const int32_t y0 = std::max(0, y);
    const int32_t x1 = std::min(maxW, x + w);
    const int32_t y1 = std::min(maxH, y + h);
    if (x0 >= x1 || y0 >= y1) return;
    for (int32_t py = y0; py < y1; ++py) {
        const size_t rowOffset = static_cast<size_t>(py) * static_cast<size_t>(stride);
        if (rowOffset + static_cast<size_t>(x1) > buf.size()) break;
        auto row = buf.subspan(rowOffset + static_cast<size_t>(x0), static_cast<size_t>(x1 - x0));
        std::fill(row.begin(), row.end(), color);
    }
}
} // namespace

NokiaOsCore::NokiaOsCore(NokiaHalDevice hal)
    : hal_(hal), runtime_(std::make_unique<NokiaOsRuntime>(*this)) {
    nokia_hal_key_queue_init(&keyQueue_);
    activeMetrics_ = NokiaDisplayEngine::computeViewport(physW_, physH_, dpi_, 128, 160, ScaleMode::ADAPTIVE);
}

NokiaOsCore::~NokiaOsCore() {
    if (hal_.display.shutdown) {
        hal_.display.shutdown(hal_.user_ctx);
    }
}

uint64_t NokiaOsCore::halMonotonicMs() const {
    return hal_.timer.monotonic_ms ? hal_.timer.monotonic_ms(hal_.user_ctx) : 0ULL;
}

void NokiaOsCore::initialize(int32_t physW, int32_t physH, int32_t dpi) {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!initialized_) {
            if (hal_.display.init) {
                int32_t hwW = physW;
                int32_t hwH = physH;
                int32_t hwDpi = dpi;
                hal_.display.init(hal_.user_ctx, &hwW, &hwH, &hwDpi);
                if (physW <= 0) physW = hwW;
                if (physH <= 0) physH = hwH;
                if (dpi <= 0) dpi = hwDpi;
            }
            bootTimeMs_ = halMonotonicMs();
            initialized_ = true;
        }
        physW_ = physW > 0 ? physW : 512;
        physH_ = physH > 0 ? physH : 640;
        dpi_ = dpi > 0 ? dpi : 240;
        activeMetrics_ = NokiaDisplayEngine::computeViewport(physW_, physH_, dpi_, 128, 160, activeMetrics_.mode);
        state_ = OsLifecycleState::READY;
        if (hal_.power.set_power_mode) {
            hal_.power.set_power_mode(hal_.user_ctx, NOKIA_HW_POWER_ACTIVE);
        }
        if (!db_.isOpen() && db_.lastError().empty()) {
            std::string dir;
            if (hal_.storage.get_data_dir) {
                const char* raw = hal_.storage.get_data_dir(hal_.user_ctx);
                if (raw != nullptr && raw[0] != '\0') dir = raw;
            }
            const std::string path = dir.empty() ? ":memory:" : (dir + "/nokia_os.db");
            db_.open(path);
        }
    }
    if (runtime_) {
        std::lock_guard<std::mutex> rtLock(runtimeMutex_);
        runtime_->onCoreInitialized();
    }
}

bool NokiaOsCore::openDatabase(const std::string& explicitPath) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!explicitPath.empty()) {
        return db_.open(explicitPath);
    }
    std::string dir;
    if (hal_.storage.get_data_dir) {
        const char* raw = hal_.storage.get_data_dir(hal_.user_ctx);
        if (raw != nullptr && raw[0] != '\0') dir = raw;
    }
    const std::string path = dir.empty() ? ":memory:" : (dir + "/nokia_os.db");
    return db_.open(path);
}

namespace {
constexpr uint32_t kBootJournalMagic = 0x4E4B4254U; // 'NKBT'
constexpr const char* kBootJournalFile = "nokia_boot_journal.bin";

struct BootJournalDisk {
    uint32_t magic;
    uint32_t failureCount;
    uint8_t uncleanPending;
    uint8_t crashFlag;
    uint8_t lastMode;
    uint8_t reserved;
};
} // namespace

void NokiaOsCore::loadBootJournalUnlocked() {
    if (bootJournalLoaded_) return;
    bootJournalLoaded_ = true;
    if (!hal_.storage.exists || !hal_.storage.read_bytes) return;
    if (!hal_.storage.exists(hal_.user_ctx, kBootJournalFile)) return;
    BootJournalDisk disk{};
    const int32_t read = hal_.storage.read_bytes(
        hal_.user_ctx,
        kBootJournalFile,
        reinterpret_cast<uint8_t*>(&disk),
        sizeof(disk)
    );
    if (read == static_cast<int32_t>(sizeof(disk)) && disk.magic == kBootJournalMagic) {
        bootFailureCount_ = disk.failureCount;
        uncleanBootPending_ = (disk.uncleanPending != 0U);
        crashFlag_ = (disk.crashFlag != 0U);
        if (disk.lastMode <= static_cast<uint8_t>(NokiaBootMode::CRASH_RECOVERY)) {
            activeBootMode_ = static_cast<NokiaBootMode>(disk.lastMode);
        }
    }
}

void NokiaOsCore::persistBootJournalUnlocked() const {
    if (!hal_.storage.write_bytes) return;
    const BootJournalDisk disk{
        .magic = kBootJournalMagic,
        .failureCount = bootFailureCount_,
        .uncleanPending = uncleanBootPending_ ? static_cast<uint8_t>(1U) : static_cast<uint8_t>(0U),
        .crashFlag = crashFlag_ ? static_cast<uint8_t>(1U) : static_cast<uint8_t>(0U),
        .lastMode = static_cast<uint8_t>(activeBootMode_),
        .reserved = 0U
    };
    hal_.storage.write_bytes(
        hal_.user_ctx,
        kBootJournalFile,
        reinterpret_cast<const uint8_t*>(&disk),
        sizeof(disk)
    );
}

NokiaBootMode NokiaOsCore::beginBoot(NokiaBootMode requestedMode) {
    std::lock_guard<std::mutex> lock(mutex_);
    loadBootJournalUnlocked();
    bootTimeMs_ = halMonotonicMs();

    if (uncleanBootPending_) {
        bootFailureCount_ += 1U;
    }

    NokiaBootMode resolved = requestedMode;
    if (requestedMode != NokiaBootMode::RECOVERY &&
        (crashFlag_ || bootFailureCount_ >= 2U)) {
        resolved = NokiaBootMode::CRASH_RECOVERY;
    }

    activeBootMode_ = resolved;
    uncleanBootPending_ = true;
    state_ = (resolved == NokiaBootMode::RECOVERY) ? OsLifecycleState::RECOVERY :
             (resolved == NokiaBootMode::CRASH_RECOVERY) ? OsLifecycleState::CRASH_RECOVERY :
             OsLifecycleState::BOOTING;
    persistBootJournalUnlocked();
    return resolved;
}

void NokiaOsCore::markBootHealthy() {
    std::lock_guard<std::mutex> lock(mutex_);
    loadBootJournalUnlocked();
    bootFailureCount_ = 0U;
    uncleanBootPending_ = false;
    crashFlag_ = false;
    state_ = OsLifecycleState::READY;
    persistBootJournalUnlocked();
}

void NokiaOsCore::recordCrashMarker() {
    std::lock_guard<std::mutex> lock(mutex_);
    loadBootJournalUnlocked();
    bootFailureCount_ += 1U;
    crashFlag_ = true;
    uncleanBootPending_ = false;
    state_ = OsLifecycleState::CRASH_RECOVERY;
    persistBootJournalUnlocked();
}

void NokiaOsCore::shutdownCleanly() {
    std::lock_guard<std::mutex> lock(mutex_);
    loadBootJournalUnlocked();
    torchOn_ = false;
    if (hal_.power.set_torch) {
        hal_.power.set_torch(hal_.user_ctx, false);
    }
    uncleanBootPending_ = false;
    crashFlag_ = false;
    bootFailureCount_ = 0U;
    state_ = OsLifecycleState::POWER_OFF;
    persistBootJournalUnlocked();
    if (hal_.power.set_power_mode) {
        hal_.power.set_power_mode(hal_.user_ctx, NOKIA_HW_POWER_OFF);
    }
}

void NokiaOsCore::setLifecycleState(OsLifecycleState state) {
    std::lock_guard<std::mutex> lock(mutex_);
    state_ = state;
    if (hal_.power.set_power_mode) {
        const NokiaHwPowerMode hwMode =
            (state == OsLifecycleState::POWER_OFF) ? NOKIA_HW_POWER_OFF :
            (state == OsLifecycleState::SLEEP) ? NOKIA_HW_POWER_SLEEP :
            NOKIA_HW_POWER_ACTIVE;
        hal_.power.set_power_mode(hal_.user_ctx, hwMode);
    }
}

OsLifecycleState NokiaOsCore::lifecycleState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return state_;
}

NokiaBootMode NokiaOsCore::activeBootMode() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return activeBootMode_;
}

uint32_t NokiaOsCore::bootFailureCount() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return bootFailureCount_;
}

void NokiaOsCore::setPhysicalDisplay(int32_t physW, int32_t physH, int32_t dpi) {
    std::lock_guard<std::mutex> lock(mutex_);
    physW_ = physW > 0 ? physW : physW_;
    physH_ = physH > 0 ? physH : physH_;
    dpi_ = dpi > 0 ? dpi : dpi_;
    activeMetrics_ = NokiaDisplayEngine::computeViewport(
        physW_, physH_, dpi_,
        activeMetrics_.logicalW, activeMetrics_.logicalH, activeMetrics_.mode
    );
}

DisplayMetrics NokiaOsCore::resolveAppViewport(int32_t targetLogicalW, int32_t targetLogicalH, ScaleMode mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    activeMetrics_ = NokiaDisplayEngine::computeViewport(physW_, physH_, dpi_, targetLogicalW, targetLogicalH, mode);
    return activeMetrics_;
}

DisplayMetrics NokiaOsCore::currentViewport() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return activeMetrics_;
}

void NokiaOsCore::setDisplayBrightness(uint8_t percent) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.display.set_brightness) {
        hal_.display.set_brightness(hal_.user_ctx, percent);
    }
}

void NokiaOsCore::pushKey(NokiaKeyCode code, bool pressed) {
    std::lock_guard<std::mutex> lock(mutex_);
    nokia_hal_key_queue_push(&keyQueue_, code, pressed, halMonotonicMs());
    keyCount_++;
}

bool NokiaOsCore::pollKey(NokiaHalKeyEvent& outEvent) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.input.poll_key && hal_.input.poll_key(hal_.user_ctx, &outEvent)) {
        return true;
    }
    return nokia_hal_key_queue_pop(&keyQueue_, &outEvent);
}

bool NokiaOsCore::handleStandbyKey(NokiaKeyCode code, bool isLongPress) {
    if (code == NOKIA_KEY_UP && isLongPress) {
        toggleTorch();
        return true;
    }
    return false;
}

uint64_t NokiaOsCore::totalKeyEvents() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return keyCount_;
}

void NokiaOsCore::playBeep(uint32_t freqHz, uint32_t durationMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.audio.beep) {
        hal_.audio.beep(hal_.user_ctx, freqHz, durationMs);
    }
}

void NokiaOsCore::vibrate(uint32_t durationMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.power.vibrate) {
        hal_.power.vibrate(hal_.user_ctx, durationMs);
    }
}

void NokiaOsCore::setTorch(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    torchOn_ = enabled;
    if (hal_.power.set_torch) {
        hal_.power.set_torch(hal_.user_ctx, enabled);
    }
}

bool NokiaOsCore::toggleTorch() {
    std::lock_guard<std::mutex> lock(mutex_);
    torchOn_ = !torchOn_;
    if (hal_.power.set_torch) {
        hal_.power.set_torch(hal_.user_ctx, torchOn_);
    }
    return torchOn_;
}

bool NokiaOsCore::isTorchOn() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.power.get_torch) {
        return hal_.power.get_torch(hal_.user_ctx);
    }
    return torchOn_;
}

uint8_t NokiaOsCore::batteryPercent() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return hal_.power.get_battery_percent ? hal_.power.get_battery_percent(hal_.user_ctx) : 100;
}

bool NokiaOsCore::isCharging() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return hal_.power.is_charging ? hal_.power.is_charging(hal_.user_ctx) : false;
}

uint64_t NokiaOsCore::uptimeMs() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!initialized_ || bootTimeMs_ == 0) return 0ULL;
    const uint64_t now = halMonotonicMs();
    return now >= bootTimeMs_ ? (now - bootTimeMs_) : 0ULL;
}

NokiaMailAppMode NokiaOsCore::mailMode() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.mail.get_mode) {
        return hal_.mail.get_mode(hal_.user_ctx);
    }
    return mailService_.mode();
}

void NokiaOsCore::setMailMode(NokiaMailAppMode mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    mailService_.setMode(mode);
    if (hal_.mail.set_mode) {
        hal_.mail.set_mode(hal_.user_ctx, mode);
    }
}

void NokiaOsCore::setMailSmtpConfig(const NokiaSmtpConfig& cfg) {
    std::lock_guard<std::mutex> lock(mutex_);
    mailService_.setSmtpConfig(cfg);
}

NokiaSmtpConfig NokiaOsCore::mailSmtpConfig() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mailService_.smtpConfig();
}

bool NokiaOsCore::isMailSmtpConfigured() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (mailService_.isConfigured()) return true;
    return hal_.mail.is_smtp_configured && hal_.mail.is_smtp_configured(hal_.user_ctx);
}

std::string NokiaOsCore::mailBuildRfc5322(
    const std::string& fromEmail,
    const std::string& fromName,
    const std::string& toEmail,
    const std::string& subject,
    const std::string& body,
    const std::string& dateRfc2822
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return NokiaMailService::buildRfc5322Message(
        fromEmail, fromName, toEmail, subject, body, dateRfc2822
    );
}

bool NokiaOsCore::mediaOpen(const char* path, NokiaMediaKind kind) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!hal_.media.open) return false;
    return hal_.media.open(hal_.user_ctx, path, kind);
}

bool NokiaOsCore::mediaPlay() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!hal_.media.play) return false;
    return hal_.media.play(hal_.user_ctx);
}

bool NokiaOsCore::mediaPause() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!hal_.media.pause) return false;
    return hal_.media.pause(hal_.user_ctx);
}

void NokiaOsCore::mediaStop() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.media.stop) {
        hal_.media.stop(hal_.user_ctx);
    }
}

bool NokiaOsCore::mediaSeekMs(uint64_t positionMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!hal_.media.seek_ms) return false;
    return hal_.media.seek_ms(hal_.user_ctx, positionMs);
}

void NokiaOsCore::mediaSetVolume(uint8_t percent) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.media.set_volume) {
        hal_.media.set_volume(hal_.user_ctx, percent > 100 ? 100 : percent);
    }
}

void NokiaOsCore::mediaSetMuted(bool muted) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.media.set_muted) {
        hal_.media.set_muted(hal_.user_ctx, muted);
    }
}

NokiaMediaState NokiaOsCore::mediaState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return hal_.media.get_state ? hal_.media.get_state(hal_.user_ctx) : NOKIA_MEDIA_IDLE;
}

uint64_t NokiaOsCore::mediaPositionMs() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return hal_.media.get_position_ms ? hal_.media.get_position_ms(hal_.user_ctx) : 0ULL;
}

uint64_t NokiaOsCore::mediaDurationMs() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return hal_.media.get_duration_ms ? hal_.media.get_duration_ms(hal_.user_ctx) : 0ULL;
}

bool NokiaOsCore::mediaIsAudioFile(const std::string& name, const std::string& mimeType, const std::string& folder) {
    return NokiaMediaPlayerService::isAudioFile(name, mimeType, folder);
}

bool NokiaOsCore::mediaIsVideoFile(const std::string& name, const std::string& mimeType, const std::string& folder) {
    return NokiaMediaPlayerService::isVideoFile(name, mimeType, folder);
}

NokiaMediaKind NokiaOsCore::mediaClassifyKind(const std::string& name, const std::string& mimeType, const std::string& folder) {
    return NokiaMediaPlayerService::classifyMediaKind(name, mimeType, folder);
}

MediaKeyAction NokiaOsCore::mediaHandleMusicKey(NokiaKeyCode code, bool isLongPress, bool isRepeat) noexcept {
    return NokiaMediaPlayerService::handleMusicKey(code, isLongPress, isRepeat);
}

MediaKeyAction NokiaOsCore::mediaHandleVideoKey(NokiaKeyCode code, bool isLongPress, bool isRepeat) noexcept {
    return NokiaMediaPlayerService::handleVideoKey(code, isLongPress, isRepeat);
}

uint64_t NokiaOsCore::mediaSeekDeltaForKey(bool isForward, bool isRepeat) noexcept {
    return NokiaMediaPlayerService::seekDeltaForKey(isForward, isRepeat);
}

void NokiaOsCore::musicSetPlaylist(const std::vector<NokiaMediaTrack>& tracks) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.setAudioPlaylist(tracks);
}

NokiaMusicPlayerState NokiaOsCore::musicState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.musicState();
}

bool NokiaOsCore::musicOpen(int64_t fileId, const std::string& path, const std::string& name, int32_t indexInList) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.openAudio(hal_, fileId, path, name, indexInList);
}

bool NokiaOsCore::musicPlay() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.playAudio(hal_);
}

bool NokiaOsCore::musicPause() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.pauseAudio(hal_);
}

void NokiaOsCore::musicStop() {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.stopAudio(hal_);
}

uint64_t NokiaOsCore::musicSeekBy(int64_t deltaMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.seekAudioBy(hal_, deltaMs);
}

uint64_t NokiaOsCore::musicSeekTo(uint64_t positionMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.seekAudioTo(hal_, positionMs);
}

int32_t NokiaOsCore::musicSelectTrack(int32_t index) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.selectAudioTrack(index);
}

int32_t NokiaOsCore::musicStepTrack(int32_t delta) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.stepAudioTrack(delta);
}

int32_t NokiaOsCore::musicNextIndexOnComplete(uint64_t randomSeed) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.nextIndexOnAudioComplete(randomSeed);
}

uint8_t NokiaOsCore::musicSetVolume(int32_t percent) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.setAudioVolume(hal_, percent);
}

uint8_t NokiaOsCore::musicAdjustVolume(int32_t delta) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.adjustAudioVolume(hal_, delta);
}

void NokiaOsCore::musicSetRepeat(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.setRepeat(enabled);
}

bool NokiaOsCore::musicToggleRepeat() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.toggleRepeat();
}

void NokiaOsCore::musicSetRepeatMode(int32_t mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.setRepeatMode(mode);
}

int32_t NokiaOsCore::musicCycleRepeatMode() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.cycleRepeatMode();
}

int32_t NokiaOsCore::musicRepeatMode() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.repeatMode();
}

void NokiaOsCore::musicSetShuffle(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.setShuffle(enabled);
}

bool NokiaOsCore::musicToggleShuffle() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.toggleShuffle();
}

void NokiaOsCore::musicSyncState(NokiaMediaState state, uint64_t positionMs, uint64_t durationMs, const std::string& error) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.syncAudioState(state, positionMs, durationMs, error);
}

void NokiaOsCore::videoSetPlaylist(const std::vector<NokiaMediaTrack>& tracks) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.setVideoPlaylist(tracks);
}

NokiaVideoPlayerState NokiaOsCore::videoState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.videoState();
}

bool NokiaOsCore::videoOpen(int64_t fileId, const std::string& path, const std::string& name, int32_t indexInList) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.openVideo(hal_, fileId, path, name, indexInList);
}

bool NokiaOsCore::videoPlay() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.playVideo(hal_);
}

bool NokiaOsCore::videoPause() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.pauseVideo(hal_);
}

void NokiaOsCore::videoStop() {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.stopVideo(hal_);
}

uint64_t NokiaOsCore::videoSeekBy(int64_t deltaMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.seekVideoBy(hal_, deltaMs);
}

uint64_t NokiaOsCore::videoSeekTo(uint64_t positionMs) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.seekVideoTo(hal_, positionMs);
}

int32_t NokiaOsCore::videoStep(int32_t delta) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.stepVideo(delta);
}

uint8_t NokiaOsCore::videoSetVolume(int32_t percent) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.setVideoVolume(hal_, percent);
}

uint8_t NokiaOsCore::videoAdjustVolume(int32_t delta) {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.adjustVideoVolume(hal_, delta);
}

void NokiaOsCore::videoSetMuted(bool muted) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.setVideoMuted(hal_, muted);
}

bool NokiaOsCore::videoToggleMute() {
    std::lock_guard<std::mutex> lock(mutex_);
    return mediaService_.toggleVideoMute(hal_);
}

void NokiaOsCore::videoSyncState(NokiaMediaState state, uint64_t positionMs, uint64_t durationMs, const std::string& error) {
    std::lock_guard<std::mutex> lock(mutex_);
    mediaService_.syncVideoState(state, positionMs, durationMs, error);
}

bool NokiaOsCore::cameraAvailable() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return hal_.camera.is_available ? hal_.camera.is_available(hal_.user_ctx) : false;
}

bool NokiaOsCore::cameraOpen(bool frontLens, NokiaCameraMode mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.open(hal_, frontLens, mode);
}

void NokiaOsCore::cameraClose() {
    std::lock_guard<std::mutex> lock(mutex_);
    cameraService_.close(hal_);
}

bool NokiaOsCore::cameraCapturePhoto(const char* outPath) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.capturePhoto(hal_, outPath);
}

bool NokiaOsCore::cameraStartRecording(const char* outPath) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.startRecording(hal_, outPath);
}

bool NokiaOsCore::cameraStopRecording() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.stopRecording(hal_);
}

bool NokiaOsCore::cameraPauseRecording(bool paused) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.pauseRecording(hal_, paused);
}

float NokiaOsCore::cameraSetZoom(float zoomRatio) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.setZoom(hal_, zoomRatio);
}

float NokiaOsCore::cameraAdjustZoom(float delta) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.adjustZoom(hal_, delta);
}

bool NokiaOsCore::cameraSwitchLens(bool frontLens) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.switchLens(hal_, frontLens);
}

bool NokiaOsCore::cameraSetMode(NokiaCameraMode mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.setMode(mode);
}

NokiaCameraFilter NokiaOsCore::cameraCycleFilter() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.cycleFilter(hal_);
}

NokiaCameraQuality NokiaOsCore::cameraCycleQuality() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.cycleQuality();
}

NokiaCameraSize NokiaOsCore::cameraCycleSize() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.cycleSize();
}

NokiaCameraWhiteBalance NokiaOsCore::cameraCycleWhiteBalance() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.cycleWhiteBalance(hal_);
}

int32_t NokiaOsCore::cameraCycleTimer() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.cycleTimer();
}

bool NokiaOsCore::cameraToggleNightMode() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.toggleNightMode(hal_);
}

void NokiaOsCore::cameraSetGrid(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    cameraService_.setGridEnabled(enabled);
}

bool NokiaOsCore::cameraToggleGrid() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.toggleGrid();
}

bool NokiaOsCore::cameraToggleSounds() {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.toggleSounds();
}

void NokiaOsCore::cameraSetFlash(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    cameraService_.setFlash(hal_, enabled);
}

CameraKeyAction NokiaOsCore::handleCameraKey(NokiaKeyCode code) {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.handleKey(hal_, code);
}

NokiaCameraState NokiaOsCore::cameraState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return cameraService_.state();
}

void NokiaOsCore::fsSetStorageRoot(NokiaStorageVolume volume, const std::string& rootPath, bool mounted) {
    std::lock_guard<std::mutex> lock(mutex_);
    fileService_.setStorageRoot(volume, rootPath, mounted);
}

bool NokiaOsCore::fsIsStorageMounted(NokiaStorageVolume volume) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.isStorageMounted(volume);
}

std::string NokiaOsCore::fsStorageRoot(NokiaStorageVolume volume) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.storageRoot(volume);
}

std::vector<NokiaFsEntry> NokiaOsCore::fsListEntries(
    NokiaStorageVolume volume,
    const std::string& relPath,
    FileSortOrder sortOrder,
    const std::string& searchQuery
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.listEntries(volume, relPath, sortOrder, searchQuery);
}

NokiaVolumeStats NokiaOsCore::fsVolumeStats(NokiaStorageVolume volume) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.volumeStats(volume);
}

bool NokiaOsCore::fsCreateFolder(
    NokiaStorageVolume volume,
    const std::string& parentRelPath,
    const std::string& folderName,
    std::string& outRelPath
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.createFolder(volume, parentRelPath, folderName, outRelPath);
}

bool NokiaOsCore::fsRenameEntry(
    NokiaStorageVolume volume,
    const std::string& relPath,
    const std::string& newName,
    std::string& outNewRelPath
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.renameEntry(volume, relPath, newName, outNewRelPath);
}

bool NokiaOsCore::fsCopyEntry(
    NokiaStorageVolume srcVolume,
    const std::string& srcRelPath,
    NokiaStorageVolume dstVolume,
    const std::string& dstParentRelPath,
    const std::string& preferredName,
    std::string& outDestRelPath
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.copyEntry(srcVolume, srcRelPath, dstVolume, dstParentRelPath, preferredName, outDestRelPath);
}

bool NokiaOsCore::fsMoveEntry(
    NokiaStorageVolume srcVolume,
    const std::string& srcRelPath,
    NokiaStorageVolume dstVolume,
    const std::string& dstParentRelPath,
    std::string& outDestRelPath
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.moveEntry(srcVolume, srcRelPath, dstVolume, dstParentRelPath, outDestRelPath);
}

bool NokiaOsCore::fsDeleteEntry(NokiaStorageVolume volume, const std::string& relPath) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.deleteEntry(volume, relPath);
}

bool NokiaOsCore::fsWriteTextFile(
    NokiaStorageVolume volume,
    const std::string& parentRelPath,
    const std::string& fileName,
    const std::string& content,
    std::string& outRelPath
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.writeTextFile(volume, parentRelPath, fileName, content, outRelPath);
}

void NokiaOsCore::fsSetClipboard(
    FileClipboardOp op,
    NokiaStorageVolume sourceVolume,
    const std::string& sourceRelPath,
    const std::string& displayName,
    bool isDirectory
) {
    std::lock_guard<std::mutex> lock(mutex_);
    fileService_.setClipboard(op, sourceVolume, sourceRelPath, displayName, isDirectory);
}

void NokiaOsCore::fsClearClipboard() {
    std::lock_guard<std::mutex> lock(mutex_);
    fileService_.clearClipboard();
}

NokiaFileClipboard NokiaOsCore::fsClipboard() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.clipboard();
}

bool NokiaOsCore::fsPasteClipboard(
    NokiaStorageVolume dstVolume,
    const std::string& dstParentRelPath,
    std::string& outDestRelPath
) {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.pasteClipboard(dstVolume, dstParentRelPath, outDestRelPath);
}

FileSortOrder NokiaOsCore::fsSortOrder() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.sortOrder();
}

FileSortOrder NokiaOsCore::fsCycleSortOrder() {
    std::lock_guard<std::mutex> lock(mutex_);
    return fileService_.cycleSortOrder();
}

JarValidationStatus NokiaOsCore::fsValidateJarSize(uint64_t sizeBytes) noexcept {
    return NokiaFileManagerService::validateJarSize(sizeBytes);
}

JarValidationStatus NokiaOsCore::fsValidateJarFile(const std::string& absPath, uint64_t* outSizeBytes) {
    return NokiaFileManagerService::validateJarFile(absPath, outSizeBytes);
}

std::string NokiaOsCore::telNormalizePhoneNumber(const std::string& raw) {
    return NokiaTelephonyService::normalizePhoneNumber(raw);
}

bool NokiaOsCore::telIsEmergencyNumber(const std::string& raw) {
    return NokiaTelephonyService::isEmergencyNumber(raw);
}

std::string NokiaOsCore::telEmergencyServiceLabel(const std::string& raw) {
    return NokiaTelephonyService::emergencyServiceLabel(raw);
}

bool NokiaOsCore::telIsInternationalNumber(const std::string& raw) {
    return NokiaTelephonyService::isInternationalNumber(raw);
}

CallAuthResult NokiaOsCore::telEvaluateCallPolicy(
    const std::string& rawNumber,
    bool flightMode,
    NokiaSimState simState,
    bool pukBlocked,
    bool barOutgoing,
    bool barInternational,
    bool fixedDialling,
    bool numberInContacts
) {
    return NokiaTelephonyService::evaluateCallPolicy(
        rawNumber,
        flightMode,
        simState,
        pukBlocked,
        barOutgoing,
        barInternational,
        fixedDialling,
        numberInContacts
    );
}

ParsedMmiCommand NokiaOsCore::telParseMmiCommand(const std::string& raw) {
    return NokiaTelephonyService::parseMmiCommand(raw);
}

bool NokiaOsCore::telIsGsm7Text(const std::string& utf8Text) {
    return NokiaTelephonyService::isGsm7TextUtf8(utf8Text);
}

SmsSegmentMetrics NokiaOsCore::telCalculateSmsSegments(const std::string& utf8Text) {
    return NokiaTelephonyService::calculateSmsSegments(utf8Text);
}

int32_t NokiaOsCore::telEstimateMmsSizeKb(
    const std::string& subjectUtf8,
    const std::string& bodyUtf8,
    int32_t attachmentSizeKb
) {
    return NokiaTelephonyService::estimateMmsSizeKb(subjectUtf8, bodyUtf8, attachmentSizeKb);
}

std::string NokiaOsCore::telBuildVCard21(
    const std::string& name,
    const std::string& phone,
    const std::string& phone2,
    const std::string& email
) {
    return NokiaTelephonyService::buildVCard21(name, phone, phone2, email);
}

bool NokiaOsCore::telIsValidDtmfChar(char ch) noexcept {
    return NokiaTelephonyService::isValidDtmfChar(ch);
}

std::string NokiaOsCore::telAppendDtmfDigit(const std::string& currentBuffer, char ch) {
    return NokiaTelephonyService::appendDtmfDigit(currentBuffer, ch);
}

std::string NokiaOsCore::telBackspaceDtmfDigit(const std::string& currentBuffer) {
    return NokiaTelephonyService::backspaceDtmfDigit(currentBuffer);
}

bool NokiaOsCore::permSupportsOneTime(NokiaSandboxPermission perm) noexcept {
    return NokiaPermissionService::supportsOneTime(perm);
}

NokiaPermissionDecision NokiaOsCore::permNextDecisionCycle(NokiaPermissionDecision cur) noexcept {
    return NokiaPermissionService::nextDecisionCycle(cur);
}

int32_t NokiaOsCore::permMapMidpToken(const std::string& rawToken) {
    return NokiaPermissionService::mapMidpPermissionToken(rawToken);
}

std::vector<int32_t> NokiaOsCore::permDeclaredFromManifest(const std::string& rawManifest) {
    return NokiaPermissionService::declaredPermissionsFromManifest(rawManifest);
}

void NokiaOsCore::permSetSessionGrant(const std::string& appId, int32_t permId, bool granted) {
    std::lock_guard<std::mutex> lock(mutex_);
    permissionService_.setSessionGrant(appId, permId, granted);
}

bool NokiaOsCore::permHasSessionGrant(const std::string& appId, int32_t permId) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return permissionService_.hasSessionGrant(appId, permId);
}

void NokiaOsCore::permClearSessionForApp(const std::string& appId) {
    std::lock_guard<std::mutex> lock(mutex_);
    permissionService_.clearSessionForApp(appId);
}

void NokiaOsCore::permClearAllSessions() {
    std::lock_guard<std::mutex> lock(mutex_);
    permissionService_.clearAllSessions();
}

bool NokiaOsCore::jvmParseClassSerialized(
    const uint8_t* bytes,
    size_t size,
    std::vector<uint8_t>& outSerialized,
    std::string& outError
) {
    JvmClassFile cf;
    if (!NokiaJvmCore::parseClassFile(bytes, size, cf, outError)) {
        outSerialized.clear();
        return false;
    }
    outSerialized = NokiaJvmCore::serializeClassFile(cf);
    return true;
}

int32_t NokiaOsCore::jvmCountMethodArgs(const std::string& descriptor) {
    return NokiaJvmCore::countMethodArgs(descriptor);
}

std::vector<std::string> NokiaOsCore::jvmMethodArgTypes(const std::string& descriptor) {
    return NokiaJvmCore::methodArgTypes(descriptor);
}

std::string NokiaOsCore::jvmMethodReturnType(const std::string& descriptor) {
    return NokiaJvmCore::methodReturnType(descriptor);
}

int32_t NokiaOsCore::jvmMidpKeyToGameAction(int32_t keyCode) noexcept {
    return NokiaJvmCore::midpKeyToGameAction(keyCode);
}

int32_t NokiaOsCore::jvmMidpGameActionToKeyCode(int32_t action) noexcept {
    return NokiaJvmCore::midpGameActionToKeyCode(action);
}

std::string NokiaOsCore::jvmMidpKeyName(int32_t keyCode) {
    return NokiaJvmCore::midpKeyName(keyCode);
}

std::string NokiaOsCore::jvmHostSuperClass(const std::string& internalName) {
    return NokiaJvmCore::hostSuperClass(internalName);
}

void NokiaOsCore::renderAdaptiveCanvas(
    uint32_t* rgbaPixels,
    int32_t stridePixels,
    int32_t bufWidth,
    int32_t bufHeight,
    int32_t targetLogicalW,
    int32_t targetLogicalH,
    ScaleMode mode,
    int32_t tick
) {
    if (!rgbaPixels || bufWidth <= 0 || bufHeight <= 0 || stridePixels < bufWidth) return;

    DisplayMetrics m;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        m = NokiaDisplayEngine::computeViewport(bufWidth, bufHeight, dpi_, targetLogicalW, targetLogicalH, mode);
        activeMetrics_ = m;
    }

    const size_t totalPixels = static_cast<size_t>(stridePixels) * static_cast<size_t>(bufHeight);
    const std::span<uint32_t> pixelSpan(rgbaPixels, totalPixels);

    // Clear physical screen outside resolved viewport
    fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, 0, 0, bufWidth, bufHeight, packRgba(10, 18, 28));

    // Fill active compositor viewport
    fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, m.vpX, m.vpY, m.vpW, m.vpH, packRgba(15, 35, 52));

    // Adaptive density-calibrated grid
    const int32_t stepX = std::max(12, m.vpW / std::max(8, m.logicalW / 16));
    const int32_t stepY = std::max(12, m.vpH / std::max(8, m.logicalH / 16));
    const uint32_t gridCol = packRgba(26, 62, 90);
    for (int32_t x = m.vpX; x < m.vpX + m.vpW; x += stepX) {
        fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, x, m.vpY, 1, m.vpH, gridCol);
    }
    for (int32_t y = m.vpY; y < m.vpY + m.vpH; y += stepY) {
        fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, m.vpX, y, m.vpW, 1, gridCol);
    }

    // Viewport safe-area border
    const uint32_t borderCol = packRgba(11, 87, 208);
    fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, m.vpX, m.vpY, m.vpW, 3, borderCol);
    fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, m.vpX, m.vpY + m.vpH - 3, m.vpW, 3, borderCol);
    fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, m.vpX, m.vpY, 3, m.vpH, borderCol);
    fillRect(pixelSpan, stridePixels, bufWidth, bufHeight, m.vpX + m.vpW - 3, m.vpY, 3, m.vpH, borderCol);

    // Responsive test sprite inside viewport
    const int32_t boxSize = std::max(14, std::min(m.vpW, m.vpH) / 9);
    const int32_t spanX = std::max(1, m.vpW - boxSize - 16);
    const int32_t spanY = std::max(1, m.vpH - boxSize - 16);
    int32_t px = (tick * 7) % (spanX * 2);
    if (px > spanX) px = spanX * 2 - px;
    int32_t py = (tick * 5) % (spanY * 2);
    if (py > spanY) py = spanY * 2 - py;

    fillRect(
        pixelSpan, stridePixels, bufWidth, bufHeight,
        m.vpX + 8 + px, m.vpY + 8 + py, boxSize, boxSize,
        packRgba(52, 211, 153)
    );

    if (hal_.display.present_rgba) {
        hal_.display.present_rgba(hal_.user_ctx, rgbaPixels, bufWidth, bufHeight);
    }
}

void NokiaOsCore::radioSetStations(const std::vector<NokiaRadioStation>& stations) {
    std::lock_guard<std::mutex> lock(mutex_);
    radioService_.setStations(stations);
}

void NokiaOsCore::radioClearStations() {
    std::lock_guard<std::mutex> lock(mutex_);
    radioService_.clearStations();
}

int32_t NokiaOsCore::radioStationCount() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.stationCount();
}

int32_t NokiaOsCore::radioCurrentIndex() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.currentIndex();
}

int32_t NokiaOsCore::radioSelectStation(int32_t index) {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.selectStation(index);
}

int32_t NokiaOsCore::radioStepStation(int32_t delta) {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.stepStation(delta);
}

NokiaRadioStation NokiaOsCore::radioCurrentStation() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.currentStation();
}

void NokiaOsCore::radioSetPlayState(RadioPlayState state) {
    std::lock_guard<std::mutex> lock(mutex_);
    radioService_.setPlayState(state);
}

RadioPlayState NokiaOsCore::radioPlayState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.playState();
}

void NokiaOsCore::radioSetLastError(const std::string& error) {
    std::lock_guard<std::mutex> lock(mutex_);
    radioService_.setLastError(error);
}

std::string NokiaOsCore::radioLastError() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.lastError();
}

void NokiaOsCore::radioSetLoudspeaker(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    radioService_.setLoudspeaker(enabled);
}

bool NokiaOsCore::radioIsLoudspeaker() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.isLoudspeaker();
}

void NokiaOsCore::radioSetTunerMode(RadioTunerMode mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    radioService_.setTunerMode(mode);
}

RadioTunerMode NokiaOsCore::radioTunerMode() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.tunerMode();
}

bool NokiaOsCore::radioIsHwAvailable() const {
    return hal_.radio.is_available && hal_.radio.is_available(hal_.user_ctx);
}

bool NokiaOsCore::radioHwOpen() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!hal_.radio.is_available || !hal_.radio.is_available(hal_.user_ctx) || !hal_.radio.open) {
        radioService_.setHwPlaying(false);
        return false;
    }
    const bool ok = hal_.radio.open(hal_.user_ctx);
    if (ok && hal_.radio.set_frequency_khz) {
        hal_.radio.set_frequency_khz(hal_.user_ctx, radioService_.hwFreqKhz());
    }
    radioService_.setHwPlaying(ok);
    return ok;
}

void NokiaOsCore::radioHwClose() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.radio.close) {
        hal_.radio.close(hal_.user_ctx);
    }
    radioService_.setHwPlaying(false);
    radioService_.setHwSignalRssi(0);
}

int32_t NokiaOsCore::radioSetHwFreqKhz(int32_t freqKhz) {
    std::lock_guard<std::mutex> lock(mutex_);
    const int32_t tuned = radioService_.setHwFreqKhz(freqKhz);
    if (hal_.radio.set_frequency_khz) {
        hal_.radio.set_frequency_khz(hal_.user_ctx, tuned);
    }
    return tuned;
}

int32_t NokiaOsCore::radioHwFreqKhz() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return radioService_.hwFreqKhz();
}

int32_t NokiaOsCore::radioStepHwFreq(int32_t deltaSteps) {
    std::lock_guard<std::mutex> lock(mutex_);
    const int32_t tuned = radioService_.stepHwFreq(deltaSteps);
    if (hal_.radio.set_frequency_khz) {
        hal_.radio.set_frequency_khz(hal_.user_ctx, tuned);
    }
    return tuned;
}

int32_t NokiaOsCore::radioHwSeek(bool upward) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.radio.seek) {
        const int32_t found = hal_.radio.seek(hal_.user_ctx, upward);
        if (found > 0) {
            return radioService_.setHwFreqKhz(found);
        }
    }
    return radioService_.stepHwFreq(upward ? 1 : -1);
}

int32_t NokiaOsCore::radioHwSignal() {
    std::lock_guard<std::mutex> lock(mutex_);
    int32_t rssi = 0;
    if (hal_.radio.get_signal_rssi) {
        rssi = hal_.radio.get_signal_rssi(hal_.user_ctx);
    }
    radioService_.setHwSignalRssi(rssi);
    return radioService_.hwSignalRssi();
}

std::string NokiaOsCore::radioFormatFreqMhz(int32_t freqKhz) {
    return NokiaRadioService::formatFreqMhz(freqKhz);
}

bool NokiaOsCore::radioIsValidStreamUrl(const std::string& url, bool requireHttps) {
    return NokiaRadioService::isValidStreamUrl(url, requireHttps);
}

std::string NokiaOsCore::radioBuildApiSearchUrl(
    const std::string& host,
    const std::string& countryCode,
    const std::string& query,
    int32_t limit
) {
    return NokiaRadioService::buildApiSearchUrl(host, countryCode, query, limit);
}

double NokiaOsCore::calcEvaluateBinary(double a, double b, const std::string& op) noexcept {
    return NokiaCalculatorService::evaluateBinary(a, b, op);
}

double NokiaOsCore::calcEvaluateUnary(double value, const std::string& fn) noexcept {
    return NokiaCalculatorService::evaluateUnary(value, fn);
}

double NokiaOsCore::calcEvaluatePercent(
    double prev,
    bool hasPrev,
    const std::string& prevOp,
    double current
) noexcept {
    return NokiaCalculatorService::evaluatePercent(prev, hasPrev, prevOp, current);
}

std::string NokiaOsCore::calcFormatNumber(double value) {
    return NokiaCalculatorService::formatNumber(value);
}

std::string NokiaOsCore::themeResolveId(const std::string& rawId) {
    return NokiaThemeService::resolveThemeId(rawId);
}

std::string NokiaOsCore::themeResolveWallpaperId(const std::string& rawId) {
    return NokiaThemeService::resolveWallpaperId(rawId);
}

NokiaThemePalette NokiaOsCore::themePaletteForId(const std::string& rawId) {
    return NokiaThemeService::paletteForId(rawId);
}

std::string NokiaOsCore::themeMatchingWallpaper(const std::string& rawThemeId) {
    return NokiaThemeService::matchingWallpaperForTheme(rawThemeId);
}

std::string NokiaOsCore::themeNormalizeStandbyFontColor(const std::string& rawColor) {
    return NokiaThemeService::normalizeStandbyFontColor(rawColor);
}

bool NokiaOsCore::themeIsStandbyScrimLight(const std::string& rawFontColor) noexcept {
    return NokiaThemeService::isStandbyScrimLight(rawFontColor);
}

void NokiaOsCore::themeSetActive(const std::string& rawId) {
    std::lock_guard<std::mutex> lock(mutex_);
    themeService_.setActiveTheme(rawId);
}

std::string NokiaOsCore::themeActiveId() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return themeService_.activeThemeId();
}

void NokiaOsCore::themeSetActiveWallpaper(const std::string& rawId) {
    std::lock_guard<std::mutex> lock(mutex_);
    themeService_.setActiveWallpaper(rawId);
}

std::string NokiaOsCore::themeActiveWallpaperId() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return themeService_.activeWallpaperId();
}

NokiaProfileDefaults NokiaOsCore::profileDefaultsFor(const std::string& rawId) {
    return NokiaProfileService::defaultsFor(rawId);
}

int32_t NokiaOsCore::inputNextMode(int32_t mode) noexcept {
    return NokiaInputService::nextMode(mode);
}

int32_t NokiaOsCore::inputDefaultModeForType(int32_t inputType) noexcept {
    return NokiaInputService::defaultModeForType(inputType);
}

bool NokiaOsCore::inputIsNumericOnlyType(int32_t inputType) noexcept {
    return NokiaInputService::isNumericOnlyType(inputType);
}

bool NokiaOsCore::inputIsPasswordType(int32_t inputType) noexcept {
    return NokiaInputService::isPasswordType(inputType);
}

bool NokiaOsCore::inputAllowsModeSwitch(int32_t inputType) noexcept {
    return NokiaInputService::allowsModeSwitch(inputType);
}

int32_t NokiaOsCore::inputTypeFromHtmlType(const std::string& htmlType) noexcept {
    return NokiaInputService::inputTypeFromHtmlType(htmlType);
}

std::string NokiaOsCore::inputFormatDateDigits(const std::string& rawDigits) {
    return NokiaInputService::formatDateDigits(rawDigits);
}

std::string NokiaOsCore::inputFormatTimeDigits(const std::string& rawDigits) {
    return NokiaInputService::formatTimeDigits(rawDigits);
}

std::string NokiaOsCore::inputBadgeFor(int32_t mode, const std::string& langCode) {
    return NokiaInputService::badgeFor(mode, langCode);
}

std::vector<std::string> NokiaOsCore::inputT9Candidates(const std::string& digits) {
    return NokiaInputService::t9Candidates(digits);
}

std::string NokiaOsCore::inputCharForMultiTap(
    char keyChar,
    int32_t tapCount,
    int32_t mode,
    const std::string& langCode
) {
    return NokiaInputService::charForMultiTap(keyChar, tapCount, mode, langCode);
}

const std::vector<std::string>& NokiaOsCore::inputEmojiPalette() {
    return NokiaInputService::emojiPalette();
}

const std::vector<std::string>& NokiaOsCore::inputSymbolPalette() {
    return NokiaInputService::symbolPalette();
}

NokiaInputService::SymbolPickerNavResult NokiaOsCore::inputSymbolPickerHandleKey(
    int32_t activeTab,
    bool inTabBar,
    int32_t selectedIndex,
    int32_t keyCode
) noexcept {
    return NokiaInputService::symbolPickerHandleKey(activeTab, inTabBar, selectedIndex, keyCode);
}

void NokiaOsCore::connSyncState(const NokiaConnectivityState& state) {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.syncState(state);
}

NokiaConnectivityState NokiaOsCore::connState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.state();
}

std::string NokiaOsCore::connStatusSummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.statusSummary();
}

ConnectivityPolicyResult NokiaOsCore::connCanEnableBluetooth(bool flightMode) noexcept {
    return NokiaConnectivityService::canEnableBluetooth(flightMode);
}

ConnectivityPolicyResult NokiaOsCore::connCanEnableWifi(bool flightMode) noexcept {
    return NokiaConnectivityService::canEnableWifi(flightMode);
}

ConnectivityPolicyResult NokiaOsCore::connCanEnableMobileData(bool flightMode) noexcept {
    return NokiaConnectivityService::canEnableMobileData(flightMode);
}

ConnectivityPolicyResult NokiaOsCore::connCanEnableLocation(bool flightMode) noexcept {
    return NokiaConnectivityService::canEnableLocation(flightMode);
}

ConnectivityPolicyResult NokiaOsCore::connCanEnableHotspot(
    bool flightMode,
    const std::string& ssid,
    const std::string& password,
    const std::string& security
) {
    return NokiaConnectivityService::canEnableHotspot(flightMode, ssid, password, security);
}

bool NokiaOsCore::connIsValidHotspotPassword(
    const std::string& password,
    const std::string& security
) noexcept {
    return NokiaConnectivityService::isValidHotspotPassword(password, security);
}

std::string NokiaOsCore::connCycleHotspotSecurity(const std::string& current) {
    return NokiaConnectivityService::cycleHotspotSecurity(current);
}

std::string NokiaOsCore::connNormalizeUsbMode(const std::string& rawMode) {
    return NokiaConnectivityService::normalizeUsbMode(rawMode);
}

bool NokiaOsCore::btIsValidAddress(const std::string& raw) noexcept {
    return NokiaConnectivityService::isValidBtAddress(raw);
}

std::string NokiaOsCore::btNormalizeAddress(const std::string& raw) {
    return NokiaConnectivityService::normalizeBtAddress(raw);
}

void NokiaOsCore::btSetScanning(bool scanning, const std::string& error) {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btSetScanning(scanning, error);
}

bool NokiaOsCore::btIsScanning() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btIsScanning();
}

std::string NokiaOsCore::btLastError() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btLastError();
}

bool NokiaOsCore::btUpsertDevice(const NokiaBtDeviceInfo& dev) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btUpsertDevice(dev);
}

void NokiaOsCore::btReplaceDevices(const std::vector<NokiaBtDeviceInfo>& devices) {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btReplaceDevices(devices);
}

bool NokiaOsCore::btRemoveDevice(const std::string& rawAddress) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btRemoveDevice(rawAddress);
}

void NokiaOsCore::btClearScanResults() {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btClearScanResults();
}

std::vector<NokiaBtDeviceInfo> NokiaOsCore::btPairedDevices() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btPairedDevices();
}

std::vector<NokiaBtDeviceInfo> NokiaOsCore::btDiscoveredDevices() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btDiscoveredDevices();
}

std::vector<NokiaBtDeviceInfo> NokiaOsCore::btAllDevices() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btAllDevices();
}

bool NokiaOsCore::btFindDevice(const std::string& rawAddress, NokiaBtDeviceInfo& out) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btFindDevice(rawAddress, out);
}

bool NokiaOsCore::btMarkPaired(const std::string& rawAddress, bool paired) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btMarkPaired(rawAddress, paired);
}

bool NokiaOsCore::btMarkConnected(const std::string& rawAddress, bool connected) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btMarkConnected(rawAddress, connected);
}

bool NokiaOsCore::btHwAvailable() const {
    return hal_.bluetooth.is_available != nullptr && hal_.bluetooth.is_available(hal_.user_ctx);
}

bool NokiaOsCore::btHwEnabled() const {
    if (hal_.bluetooth.is_enabled != nullptr) {
        return hal_.bluetooth.is_enabled(hal_.user_ctx);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.state().bluetoothOn;
}

bool NokiaOsCore::btHwSetEnabled(bool enabled) {
    if (enabled) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (connectivityService_.state().flightMode) {
            return false;
        }
    }
    const bool ok = (hal_.bluetooth.set_enabled == nullptr) || hal_.bluetooth.set_enabled(hal_.user_ctx, enabled);
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        const auto st = connectivityService_.state();
        connectivityService_.setBluetooth(enabled, enabled && st.bluetoothVisible, st.bluetoothName);
    }
    return ok;
}

bool NokiaOsCore::btHwSetDiscoverable(bool discoverable, uint32_t timeoutSec) {
    const bool ok = (hal_.bluetooth.set_discoverable == nullptr) ||
        hal_.bluetooth.set_discoverable(hal_.user_ctx, discoverable, timeoutSec);
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        const auto st = connectivityService_.state();
        connectivityService_.setBluetooth(st.bluetoothOn, discoverable, st.bluetoothName);
    }
    return ok;
}

bool NokiaOsCore::btHwSetName(const std::string& name) {
    const bool ok = (hal_.bluetooth.set_name == nullptr) || hal_.bluetooth.set_name(hal_.user_ctx, name.c_str());
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        const auto st = connectivityService_.state();
        connectivityService_.setBluetooth(st.bluetoothOn, st.bluetoothVisible, name);
    }
    return ok;
}

bool NokiaOsCore::btHwStartScan() {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (connectivityService_.state().flightMode || !connectivityService_.state().bluetoothOn) {
            return false;
        }
    }
    if (hal_.bluetooth.start_scan == nullptr) return false;
    const bool ok = hal_.bluetooth.start_scan(hal_.user_ctx);
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btSetScanning(ok, ok ? "" : "Scan unavailable");
    return ok;
}

void NokiaOsCore::btHwStopScan() {
    if (hal_.bluetooth.stop_scan != nullptr) {
        hal_.bluetooth.stop_scan(hal_.user_ctx);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btSetScanning(false);
}

bool NokiaOsCore::btHwIsScanning() const {
    if (hal_.bluetooth.is_scanning != nullptr && hal_.bluetooth.is_scanning(hal_.user_ctx)) {
        return true;
    }
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.btIsScanning();
}

int32_t NokiaOsCore::btHwSyncDevicesFromHal() {
    if (hal_.bluetooth.get_devices == nullptr) return 0;
    NokiaHalBtDevice raw[32]{};
    const int32_t count = hal_.bluetooth.get_devices(hal_.user_ctx, raw, 32);
    if (count <= 0) return 0;
    std::vector<NokiaBtDeviceInfo> list;
    list.reserve(static_cast<size_t>(count));
    for (int32_t i = 0; i < count; ++i) {
        NokiaBtDeviceInfo d;
        d.address = raw[i].addr;
        d.name = raw[i].name;
        d.rssi = raw[i].rssi;
        d.deviceClass = static_cast<NokiaBtDevClass>(raw[i].dev_class);
        d.paired = raw[i].paired;
        d.connected = raw[i].connected;
        list.push_back(d);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btReplaceDevices(list);
    return static_cast<int32_t>(connectivityService_.btAllDevices().size());
}

bool NokiaOsCore::btHwPair(const std::string& rawAddress) {
    const std::string norm = NokiaConnectivityService::normalizeBtAddress(rawAddress);
    if (norm.empty() || hal_.bluetooth.pair_device == nullptr) return false;
    if (btHwIsScanning()) {
        btHwStopScan();
    }
    const bool ok = hal_.bluetooth.pair_device(hal_.user_ctx, norm.c_str());
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        connectivityService_.btMarkPaired(norm, true);
    }
    return ok;
}

bool NokiaOsCore::btHwUnpair(const std::string& rawAddress) {
    const std::string norm = NokiaConnectivityService::normalizeBtAddress(rawAddress);
    if (norm.empty() || hal_.bluetooth.unpair_device == nullptr) return false;
    const bool ok = hal_.bluetooth.unpair_device(hal_.user_ctx, norm.c_str());
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        connectivityService_.btMarkPaired(norm, false);
    }
    return ok;
}

bool NokiaOsCore::btHwConnect(const std::string& rawAddress) {
    const std::string norm = NokiaConnectivityService::normalizeBtAddress(rawAddress);
    if (norm.empty() || hal_.bluetooth.connect_device == nullptr) return false;
    const bool ok = hal_.bluetooth.connect_device(hal_.user_ctx, norm.c_str());
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        connectivityService_.btMarkConnected(norm, true);
    }
    return ok;
}

void NokiaOsCore::btHwDisconnect(const std::string& rawAddress) {
    const std::string norm = NokiaConnectivityService::normalizeBtAddress(rawAddress);
    if (norm.empty()) return;
    if (hal_.bluetooth.disconnect_device != nullptr) {
        hal_.bluetooth.disconnect_device(hal_.user_ctx, norm.c_str());
    }
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.btMarkConnected(norm, false);
}

bool NokiaOsCore::btHwSendFile(const std::string& rawAddress, const std::string& filePath) {
    const std::string norm = NokiaConnectivityService::normalizeBtAddress(rawAddress);
    if (norm.empty() || filePath.empty() || hal_.bluetooth.send_file == nullptr) return false;
    return hal_.bluetooth.send_file(hal_.user_ctx, norm.c_str(), filePath.c_str());
}

bool NokiaOsCore::wifiIsValidSsid(const std::string& raw) {
    return NokiaConnectivityService::isValidWifiSsid(raw);
}

std::string NokiaOsCore::wifiNormalizeSsid(const std::string& raw) {
    return NokiaConnectivityService::normalizeWifiSsid(raw);
}

std::string NokiaOsCore::wifiSecurityLabel(NokiaWifiSecType sec) {
    return NokiaConnectivityService::wifiSecurityLabel(sec);
}

void NokiaOsCore::wifiSetScanning(bool scanning, const std::string& error) {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.wifiSetScanning(scanning, error);
}

bool NokiaOsCore::wifiIsScanning() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiIsScanning();
}

std::string NokiaOsCore::wifiLastError() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiLastError();
}

bool NokiaOsCore::wifiUpsertNetwork(const NokiaWifiNetworkInfo& net) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiUpsertNetwork(net);
}

void NokiaOsCore::wifiReplaceNetworks(const std::vector<NokiaWifiNetworkInfo>& networks) {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.wifiReplaceNetworks(networks);
}

void NokiaOsCore::wifiClearScanResults() {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.wifiClearScanResults();
}

std::vector<NokiaWifiNetworkInfo> NokiaOsCore::wifiAllNetworks() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiAllNetworks();
}

bool NokiaOsCore::wifiFindNetwork(const std::string& rawSsid, NokiaWifiNetworkInfo& out) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiFindNetwork(rawSsid, out);
}

bool NokiaOsCore::wifiMarkConnected(const std::string& rawSsid, bool connected) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiMarkConnected(rawSsid, connected);
}

bool NokiaOsCore::wifiForgetNetwork(const std::string& rawSsid) {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiForgetNetwork(rawSsid);
}

std::string NokiaOsCore::wifiConnectedSsid() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiConnectedSsid();
}

bool NokiaOsCore::wifiHwAvailable() const {
    return hal_.wifi.is_available != nullptr && hal_.wifi.is_available(hal_.user_ctx);
}

bool NokiaOsCore::wifiHwEnabled() const {
    if (hal_.wifi.is_enabled != nullptr) {
        return hal_.wifi.is_enabled(hal_.user_ctx);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.state().wifiEnabled;
}

bool NokiaOsCore::wifiHwSetEnabled(bool enabled) {
    if (enabled) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (connectivityService_.state().flightMode) {
            return false;
        }
    }
    const bool ok = (hal_.wifi.set_enabled == nullptr) || hal_.wifi.set_enabled(hal_.user_ctx, enabled);
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        const auto st = connectivityService_.state();
        connectivityService_.setWifi(enabled, enabled && st.wifiConnected);
    }
    return ok;
}

bool NokiaOsCore::wifiHwStartScan() {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (connectivityService_.state().flightMode || !connectivityService_.state().wifiEnabled) {
            return false;
        }
    }
    if (hal_.wifi.start_scan == nullptr) return false;
    const bool ok = hal_.wifi.start_scan(hal_.user_ctx);
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.wifiSetScanning(false, ok ? "" : "Scan unavailable");
    return ok;
}

bool NokiaOsCore::wifiHwIsScanning() const {
    if (hal_.wifi.is_scanning != nullptr && hal_.wifi.is_scanning(hal_.user_ctx)) {
        return true;
    }
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.wifiIsScanning();
}

int32_t NokiaOsCore::wifiHwSyncNetworksFromHal() {
    if (hal_.wifi.get_networks == nullptr) return 0;
    NokiaHalWifiNetwork raw[32]{};
    const int32_t count = hal_.wifi.get_networks(hal_.user_ctx, raw, 32);
    if (count <= 0) return 0;
    std::vector<NokiaWifiNetworkInfo> list;
    list.reserve(static_cast<size_t>(count));
    for (int32_t i = 0; i < count; ++i) {
        NokiaWifiNetworkInfo n;
        n.ssid = raw[i].ssid;
        n.bssid = raw[i].bssid;
        n.rssi = raw[i].rssi;
        n.freqMhz = raw[i].freq_mhz;
        n.security = static_cast<NokiaWifiSecType>(raw[i].security);
        n.saved = raw[i].saved;
        n.connected = raw[i].connected;
        list.push_back(n);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.wifiReplaceNetworks(list);
    return static_cast<int32_t>(connectivityService_.wifiAllNetworks().size());
}

bool NokiaOsCore::wifiHwConnect(const std::string& ssid, const std::string& password, NokiaWifiSecType security) {
    const std::string cleanSsid = NokiaConnectivityService::normalizeWifiSsid(ssid);
    if (cleanSsid.empty() || hal_.wifi.connect_network == nullptr) return false;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (connectivityService_.state().flightMode) return false;
    }
    const bool ok = hal_.wifi.connect_network(
        hal_.user_ctx,
        cleanSsid.c_str(),
        password.c_str(),
        static_cast<NokiaWifiSecurity>(security)
    );
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        connectivityService_.setWifi(true, true);
        connectivityService_.wifiMarkConnected(cleanSsid, true);
    }
    return ok;
}

void NokiaOsCore::wifiHwDisconnect() {
    if (hal_.wifi.disconnect != nullptr) {
        hal_.wifi.disconnect(hal_.user_ctx);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    const std::string cur = connectivityService_.wifiConnectedSsid();
    if (!cur.empty()) {
        connectivityService_.wifiMarkConnected(cur, false);
    }
    connectivityService_.setWifi(connectivityService_.state().wifiEnabled, false);
}

bool NokiaOsCore::wifiHwForget(const std::string& ssid) {
    const std::string cleanSsid = NokiaConnectivityService::normalizeWifiSsid(ssid);
    if (cleanSsid.empty() || hal_.wifi.forget_network == nullptr) return false;
    const bool ok = hal_.wifi.forget_network(hal_.user_ctx, cleanSsid.c_str());
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        connectivityService_.wifiForgetNetwork(cleanSsid);
    }
    return ok;
}

void NokiaOsCore::hotspotSyncTelemetry(int32_t clientCount, const std::string& gatewayIp, const std::string& error) {
    std::lock_guard<std::mutex> lock(mutex_);
    connectivityService_.hotspotSyncTelemetry(clientCount, gatewayIp, error);
}

int32_t NokiaOsCore::hotspotClientCount() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.hotspotClientCount();
}

std::string NokiaOsCore::hotspotGatewayIp() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.hotspotGatewayIp();
}

std::string NokiaOsCore::hotspotLastError() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.hotspotLastError();
}

bool NokiaOsCore::hotspotHwAvailable() const {
    return hal_.hotspot.is_available != nullptr && hal_.hotspot.is_available(hal_.user_ctx);
}

bool NokiaOsCore::hotspotHwActive() const {
    if (hal_.hotspot.is_active != nullptr) {
        return hal_.hotspot.is_active(hal_.user_ctx);
    }
    std::lock_guard<std::mutex> lock(mutex_);
    return connectivityService_.state().hotspotOn;
}

bool NokiaOsCore::hotspotHwSetEnabled(
    bool enabled,
    const std::string& ssid,
    const std::string& password,
    const std::string& security
) {
    if (enabled) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (connectivityService_.state().flightMode) return false;
        if (NokiaConnectivityService::canEnableHotspot(false, ssid, password, security) !=
            ConnectivityPolicyResult::ALLOW) {
            return false;
        }
    }
    if (hal_.hotspot.set_enabled == nullptr) return false;
    const bool ok = hal_.hotspot.set_enabled(hal_.user_ctx, enabled, ssid.c_str(), password.c_str(), security.c_str());
    if (ok) {
        std::lock_guard<std::mutex> lock(mutex_);
        connectivityService_.setHotspot(enabled, ssid, security);
        if (enabled) {
            char ipBuf[48] = {0};
            if (hal_.hotspot.get_ip_address != nullptr) {
                hal_.hotspot.get_ip_address(hal_.user_ctx, ipBuf, sizeof(ipBuf));
            }
            const int32_t clients = hal_.hotspot.get_client_count != nullptr
                ? hal_.hotspot.get_client_count(hal_.user_ctx)
                : 0;
            connectivityService_.hotspotSyncTelemetry(clients, ipBuf);
        }
    }
    return ok;
}

void NokiaOsCore::hotspotHwSyncFromHal() {
    if (hal_.hotspot.is_active == nullptr) return;
    const bool active = hal_.hotspot.is_active(hal_.user_ctx);
    int32_t clients = 0;
    char ipBuf[48] = {0};
    if (active) {
        if (hal_.hotspot.get_client_count != nullptr) {
            clients = hal_.hotspot.get_client_count(hal_.user_ctx);
        }
        if (hal_.hotspot.get_ip_address != nullptr) {
            hal_.hotspot.get_ip_address(hal_.user_ctx, ipBuf, sizeof(ipBuf));
        }
    }
    std::lock_guard<std::mutex> lock(mutex_);
    const auto st = connectivityService_.state();
    connectivityService_.setHotspot(active, st.hotspotSsid, st.hotspotSecurity);
    connectivityService_.hotspotSyncTelemetry(clients, ipBuf);
}

void NokiaOsCore::settingsSyncState(const NokiaSettingsState& state) {
    std::lock_guard<std::mutex> lock(mutex_);
    settingsService_.syncState(state);
}

NokiaSettingsState NokiaOsCore::settingsState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return settingsService_.state();
}

std::string NokiaOsCore::settingsStatusSummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return settingsService_.statusSummary();
}

std::string NokiaOsCore::settingsNormalizeLanguageCode(const std::string& rawCode) {
    return NokiaSettingsService::normalizeLanguageCode(rawCode);
}

std::string NokiaOsCore::settingsLanguageLabel(const std::string& rawCode) {
    return NokiaSettingsService::languageLabel(rawCode);
}

bool NokiaOsCore::settingsIsRtlLanguage(const std::string& rawCode) {
    return NokiaSettingsService::isRtlLanguage(rawCode);
}

const NokiaLocaleStrings& NokiaOsCore::localeStringsFor(std::string_view langCode) noexcept {
    return getNokiaLocaleStrings(langCode);
}

std::string NokiaOsCore::settingsNormalizeDateFormat(const std::string& rawFormat) {
    return NokiaSettingsService::normalizeDateFormat(rawFormat);
}

std::string NokiaOsCore::settingsFormatTimeHm(int32_t hour24, int32_t minute, bool time24h) {
    return NokiaSettingsService::formatTimeHm(hour24, minute, time24h);
}

bool NokiaOsCore::settingsIsValidApn(const std::string& rawApn) noexcept {
    return NokiaSettingsService::isValidApn(rawApn);
}

bool NokiaOsCore::settingsIsValidProxyPort(int32_t port) noexcept {
    return NokiaSettingsService::isValidProxyPort(port);
}

std::string NokiaOsCore::settingsNormalizeApnAuth(const std::string& rawAuth) {
    return NokiaSettingsService::normalizeApnAuth(rawAuth);
}

std::string NokiaOsCore::settingsNormalizeDualSimMode(const std::string& rawMode) {
    return NokiaSettingsService::normalizeDualSimMode(rawMode);
}

SimSlotResolution NokiaOsCore::settingsResolveSimSlot(
    SimActionKind kind,
    const std::string& dualSimMode,
    const std::string& defaultPref,
    bool sim1Ready,
    bool sim2Ready
) {
    return NokiaSettingsService::resolveSimSlot(kind, dualSimMode, defaultPref, sim1Ready, sim2Ready);
}

void NokiaOsCore::a11ySetProvider(const NokiaAccessibilityOps* ops) {
    accessibilityService_.setProvider(ops);
}

NokiaA11yConfig NokiaOsCore::a11ySetConfig(const NokiaA11yConfig& config) {
    accessibilityService_.setConfig(config);
    return accessibilityService_.config();
}

NokiaA11yConfig NokiaOsCore::a11yConfig() const {
    return accessibilityService_.config();
}

bool NokiaOsCore::a11yIsScreenReaderActive() const {
    return accessibilityService_.isScreenReaderActive();
}

bool NokiaOsCore::a11yShouldAnnounce(const std::string& message) const {
    return accessibilityService_.shouldAnnounce(message);
}

bool NokiaOsCore::a11yShouldSpeak(const std::string& message) const {
    return accessibilityService_.shouldSpeak(message);
}

void NokiaOsCore::a11yRecordAnnouncement(const std::string& message) {
    accessibilityService_.recordAnnouncement(message);
}

std::string NokiaOsCore::a11yLastAnnouncement() const {
    return accessibilityService_.lastAnnouncement();
}

std::string NokiaOsCore::a11yStatusSummary() const {
    return accessibilityService_.statusSummary();
}

NokiaServiceStatus NokiaOsCore::a11yAnnounce(const std::string& message, NokiaA11yPriority priority) {
    return accessibilityService_.announce(message, priority);
}

NokiaServiceStatus NokiaOsCore::a11ySpeak(const std::string& message, bool interruptPrevious) {
    return accessibilityService_.speak(message, interruptPrevious);
}

void NokiaOsCore::a11yStopSpeaking() {
    accessibilityService_.stopSpeaking();
}

void NokiaOsCore::alertSyncConfig(const EmergencyAlertConfig& config) {
    std::lock_guard<std::mutex> lock(mutex_);
    emergencyAlertService_.syncConfig(config);
}

EmergencyAlertConfig NokiaOsCore::alertConfig() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.config();
}

bool NokiaOsCore::alertCanDisableCategory(int32_t categoryId) noexcept {
    return NokiaEmergencyAlertService::canDisableCategory(categoryId);
}

int32_t NokiaOsCore::alertChannelForCategory(int32_t categoryId) noexcept {
    return NokiaEmergencyAlertService::channelForCategory(categoryId);
}

std::string NokiaOsCore::alertCategoryLabel(int32_t categoryId) {
    return NokiaEmergencyAlertService::categoryLabel(categoryId);
}

bool NokiaOsCore::alertIsCategoryEnabled(int32_t categoryId) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.isCategoryEnabled(categoryId);
}

bool NokiaOsCore::alertSetCategoryEnabled(int32_t categoryId, bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.setCategoryEnabled(categoryId, enabled);
}

bool NokiaOsCore::alertShouldDisplay(int32_t categoryId) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.shouldDisplayAlert(categoryId);
}

bool NokiaOsCore::alertIsMandatoryCategory(int32_t categoryId) noexcept {
    return NokiaEmergencyAlertService::isMandatoryCategory(categoryId);
}

bool NokiaOsCore::alertShouldOverrideSilent(int32_t categoryId) noexcept {
    return NokiaEmergencyAlertService::shouldOverrideSilent(categoryId);
}

bool NokiaOsCore::alertDispatch(
    int32_t categoryId,
    const std::string& titleUtf8,
    const std::string& bodyUtf8,
    int64_t timestampMs
) {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.dispatchAlert(categoryId, titleUtf8, bodyUtf8, timestampMs);
}

bool NokiaOsCore::alertHasActive() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.hasActiveAlert();
}

EmergencyAlertRecord NokiaOsCore::alertActive() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.activeAlert();
}

void NokiaOsCore::alertDismissActive() {
    std::lock_guard<std::mutex> lock(mutex_);
    emergencyAlertService_.dismissActiveAlert();
}

std::vector<EmergencyAlertRecord> NokiaOsCore::alertHistory() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return emergencyAlertService_.history();
}

void NokiaOsCore::alertClearHistory() {
    std::lock_guard<std::mutex> lock(mutex_);
    emergencyAlertService_.clearHistory();
}

// ==================== Pure C++20 UI Navigation & State Engine (Phase 1) ====================

void NokiaOsCore::uiResetToStandby() {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.resetToStandby();
}

void NokiaOsCore::uiPushScreen(
    const std::string& routeKey,
    const std::string& title,
    const std::string& leftSoft,
    const std::string& centerSoft,
    const std::string& rightSoft,
    int32_t itemCount,
    int32_t initialIndex
) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.pushScreen(routeKey, title, leftSoft, centerSoft, rightSoft, itemCount, initialIndex);
}

void NokiaOsCore::uiReplaceTop(
    const std::string& routeKey,
    const std::string& title,
    const std::string& leftSoft,
    const std::string& centerSoft,
    const std::string& rightSoft,
    int32_t itemCount,
    int32_t initialIndex
) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.replaceTop(routeKey, title, leftSoft, centerSoft, rightSoft, itemCount, initialIndex);
}

bool NokiaOsCore::uiPopBack() {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.popBack();
}

void NokiaOsCore::uiPopToStandby() {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.popToStandby();
}

void NokiaOsCore::uiSetSelectedIndex(int32_t index) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.setSelectedIndex(index);
}

void NokiaOsCore::uiSetItemCount(int32_t count) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.setItemCount(count);
}

void NokiaOsCore::uiSetMainMenuGridMode(bool isGrid) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.setMainMenuGridMode(isGrid);
}

void NokiaOsCore::uiOpenContextMenu(int32_t itemCount, int32_t initialIndex) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.openContextMenu(itemCount, initialIndex);
}

void NokiaOsCore::uiCloseContextMenu() {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.closeContextMenu();
}

void NokiaOsCore::uiOpenDialog(bool isConfirm, bool confirmOnRight, const std::string& title) {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.openDialog(isConfirm, confirmOnRight, title);
}

void NokiaOsCore::uiCloseDialog() {
    std::lock_guard<std::mutex> lock(mutex_);
    uiEngine_.closeDialog();
}

int32_t NokiaOsCore::uiActiveOverlay() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return static_cast<int32_t>(uiEngine_.activeOverlay());
}

int32_t NokiaOsCore::uiContextMenuIndex() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.contextMenuIndex();
}

int32_t NokiaOsCore::uiContextMenuCount() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.contextMenuCount();
}

int32_t NokiaOsCore::uiMoveSelection(int32_t delta, int32_t itemCount, bool wrap) {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.moveSelection(delta, itemCount, wrap);
}

int32_t NokiaOsCore::uiMoveGrid3(int32_t currentIdx, int32_t size, int32_t keyCode) noexcept {
    return NokiaUiEngine::moveGrid3(currentIdx, size, static_cast<NokiaUiKey>(keyCode));
}

NokiaUiActionResult NokiaOsCore::uiHandleKey(int32_t keyCode, int32_t itemCount) {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.handleKey(static_cast<NokiaUiKey>(keyCode), itemCount);
}

NokiaUiActionResult NokiaOsCore::uiHandleOverlayKey(int32_t keyCode) {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.handleOverlayKey(static_cast<NokiaUiKey>(keyCode));
}

std::string NokiaOsCore::uiCurrentRoute() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.currentRoute();
}

std::string NokiaOsCore::uiCurrentTitle() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.currentTitle();
}

int32_t NokiaOsCore::uiCurrentSelectedIndex() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.currentSelectedIndex();
}

int32_t NokiaOsCore::uiCurrentItemCount() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.currentItemCount();
}

int32_t NokiaOsCore::uiBackstackDepth() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.backstackDepth();
}

NokiaUiSoftkeys NokiaOsCore::uiCurrentSoftkeys() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.currentSoftkeys();
}

std::vector<std::string> NokiaOsCore::uiBackstackRoutes() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.backstackRoutes();
}

int32_t NokiaOsCore::uiMainMenuItemCount() noexcept {
    return NokiaUiEngine::mainMenuItemCount();
}

std::string NokiaOsCore::uiMainMenuRouteForIndex(int32_t index) {
    return NokiaUiEngine::mainMenuRouteForIndex(index);
}

int32_t NokiaOsCore::uiSettingsHomeItemCount() noexcept {
    return NokiaUiEngine::settingsHomeItemCount();
}

std::string NokiaOsCore::uiSettingsHomeRouteForIndex(int32_t index) {
    return NokiaUiEngine::settingsHomeRouteForIndex(index);
}

int32_t NokiaOsCore::uiMessagingHomeItemCount() noexcept {
    return NokiaUiEngine::messagingHomeItemCount();
}

std::string NokiaOsCore::uiMessagingHomeRouteForIndex(int32_t index) {
    return NokiaUiEngine::messagingHomeRouteForIndex(index);
}

int32_t NokiaOsCore::uiCallRegisterHomeItemCount() noexcept {
    return NokiaUiEngine::callRegisterHomeItemCount();
}

std::string NokiaOsCore::uiCallRegisterHomeRouteForIndex(int32_t index) {
    return NokiaUiEngine::callRegisterHomeRouteForIndex(index);
}

int32_t NokiaOsCore::uiProfilesItemCount() noexcept {
    return NokiaUiEngine::profilesItemCount();
}

std::string NokiaOsCore::uiProfileIdForIndex(int32_t index) {
    return NokiaUiEngine::profileIdForIndex(index);
}

int32_t NokiaOsCore::uiMediaHomeItemCount() noexcept {
    return NokiaUiEngine::mediaHomeItemCount();
}

std::string NokiaOsCore::uiMediaHomeRouteForIndex(int32_t index) {
    return NokiaUiEngine::mediaHomeRouteForIndex(index);
}

int32_t NokiaOsCore::uiOrganiserHomeItemCount() noexcept {
    return NokiaUiEngine::organiserHomeItemCount();
}

std::string NokiaOsCore::uiOrganiserHomeRouteForIndex(int32_t index) {
    return NokiaUiEngine::organiserHomeRouteForIndex(index);
}

int32_t NokiaOsCore::uiWebHomeItemCount() noexcept {
    return NokiaUiEngine::webHomeItemCount();
}

std::string NokiaOsCore::uiWebHomeRouteForIndex(int32_t index) {
    return NokiaUiEngine::webHomeRouteForIndex(index);
}

int32_t NokiaOsCore::uiShortcutsItemCount() noexcept {
    return NokiaUiEngine::shortcutsItemCount();
}

std::string NokiaOsCore::uiShortcutIdForIndex(int32_t index) {
    return NokiaUiEngine::shortcutIdForIndex(index);
}

std::string NokiaOsCore::uiStatusSummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return uiEngine_.statusSummary();
}

bool NokiaOsCore::uiRenderFramebuffer(
    uint32_t* pixels,
    int32_t stridePx,
    int32_t width,
    int32_t height,
    const NokiaFbRenderState& state
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    NokiaFbRenderState local = state;
    local.displayDpi = dpi_;
    if (local.mode == 3 && local.heroStatus == "IMAGE_EDITOR") {
        local.editorState = &photoEditorService_.state();
        local.editorPixels = photoEditorService_.sourcePixels();
        local.editorStridePx = photoEditorService_.sourceWidth();
        local.editorWidth = photoEditorService_.sourceWidth();
        local.editorHeight = photoEditorService_.sourceHeight();
        local.headerTitle = photoEditorService_.headerTitle();
        local.headerBadge = photoEditorService_.headerBadge();
        local.softLeft = photoEditorService_.softLeftLabel();
        local.softCenter = photoEditorService_.softCenterLabel();
        local.softRight = photoEditorService_.softRightLabel();
    }
    return NokiaFramebufferRenderer::render(pixels, stridePx, width, height, uiEngine_, local);
}

void NokiaOsCore::editorOpen(int64_t fileId) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.open(fileId);
}

void NokiaOsCore::editorClearSource() {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.clearSourcePixels();
}

void NokiaOsCore::editorSetSourcePixels(
    const uint32_t* rgbaPixels,
    int32_t stridePx,
    int32_t width,
    int32_t height
) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.setSourcePixels(rgbaPixels, stridePx, width, height);
}

NokiaPhotoEditState NokiaOsCore::editorStateCopy() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return photoEditorService_.state();
}

PhotoEditorKeyResult NokiaOsCore::editorHandleKey(
    NokiaKeyCode code,
    bool isLongPress,
    int32_t repeatCount
) {
    std::lock_guard<std::mutex> lock(mutex_);
    return photoEditorService_.handleKey(code, isLongPress, repeatCount);
}

void NokiaOsCore::editorSetOverlayTextAndMove(const std::string& rawText) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.setOverlayTextAndEnterMove(rawText);
}

void NokiaOsCore::editorClearText() {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.clearText();
}

void NokiaOsCore::editorUndo() {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.undo();
}

void NokiaOsCore::editorResetAll() {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.resetAll();
}

void NokiaOsCore::editorEnterMode(PhotoEditorMode mode) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.enterMode(mode);
}

void NokiaOsCore::editorSelectTool(int32_t toolIdx) {
    std::lock_guard<std::mutex> lock(mutex_);
    constexpr int32_t kCount = static_cast<int32_t>(PhotoEditorTool::COUNT);
    const int32_t idx = ((toolIdx % kCount) + kCount) % kCount;
    photoEditorService_.moveTool(idx - photoEditorService_.state().activeToolIndex);
}

void NokiaOsCore::editorSetTextStyle(PhotoEditorTextStyle style) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.setTextStyle(style);
}

void NokiaOsCore::editorSetTextColor(PhotoEditorTextColor color) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.setTextColor(color);
}

void NokiaOsCore::editorSetBrightness(int32_t value) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.setBrightness(value);
}

void NokiaOsCore::editorSetFilter(PhotoEditorFilter filter) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.setFilter(filter);
}

void NokiaOsCore::editorRotateDraftBy(int32_t deltaDeg) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.rotateDraftBy(deltaDeg);
}

void NokiaOsCore::editorToggleDraftFlip(bool horizontal) {
    std::lock_guard<std::mutex> lock(mutex_);
    photoEditorService_.toggleDraftFlip(horizontal);
}

bool NokiaOsCore::editorHasChanges() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return photoEditorService_.state().hasChanges();
}

bool NokiaOsCore::editorRenderExportRgba(
    const uint32_t* highResSrc,
    int32_t highResStridePx,
    int32_t highResW,
    int32_t highResH,
    std::vector<uint32_t>& outRgba,
    int32_t& outW,
    int32_t& outH
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!photoEditorService_.renderExportBaseRgba(
            highResSrc, highResStridePx, highResW, highResH, outRgba, outW, outH
        )) {
        return false;
    }
    const auto& ed = photoEditorService_.state();
    if (!ed.overlayText.empty()) {
        const bool isRtl = NokiaSettingsService::isRtlLanguage(settingsService_.state().languageCode);
        NokiaFramebufferRenderer::renderPhotoOverlayText(
            outRgba.data(), outW, outW, outH, 0, 0, outW, outH, ed, isRtl
        );
    }
    return true;
}

bool NokiaOsCore::editorLoadFile(
    const std::string& path,
    int32_t maxDim,
    std::string* outError,
    int64_t expectedFileId
) {
    NokiaDecodedImage decoded;
    if (!NokiaImageCodec::decodeFile(path, maxDim, decoded, outError)) {
        return false;
    }
    std::lock_guard<std::mutex> lock(mutex_);
    if (expectedFileId >= 0 && photoEditorService_.state().fileId != expectedFileId) {
        if (outError != nullptr) *outError = "Editor photo changed while loading";
        return false;
    }
    photoEditorService_.setSourcePixels(
        decoded.rgbaPixels.data(),
        decoded.width,
        decoded.width,
        decoded.height
    );
    return true;
}

bool NokiaOsCore::editorSaveEditedJpeg(
    const std::string& srcPath,
    const std::string& dstPath,
    int32_t maxDim,
    int32_t quality,
    std::string* outError
) const {
    NokiaPhotoEditState edCopy;
    bool isRtl = false;
    std::vector<uint32_t> fallbackSrc;
    int32_t fallbackW = 0;
    int32_t fallbackH = 0;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        edCopy = photoEditorService_.state();
        isRtl = NokiaSettingsService::isRtlLanguage(settingsService_.state().languageCode);
        if (srcPath.empty() && photoEditorService_.sourcePixels() != nullptr) {
            fallbackW = photoEditorService_.sourceWidth();
            fallbackH = photoEditorService_.sourceHeight();
            const size_t n = static_cast<size_t>(fallbackW) * static_cast<size_t>(fallbackH);
            fallbackSrc.assign(photoEditorService_.sourcePixels(), photoEditorService_.sourcePixels() + n);
        }
    }

    NokiaDecodedImage decoded;
    const uint32_t* srcPtr = nullptr;
    int32_t srcW = 0;
    int32_t srcH = 0;
    if (!srcPath.empty()) {
        if (!NokiaImageCodec::decodeFile(srcPath, maxDim, decoded, outError)) {
            return false;
        }
        srcPtr = decoded.rgbaPixels.data();
        srcW = decoded.width;
        srcH = decoded.height;
    } else if (!fallbackSrc.empty() && fallbackW > 0 && fallbackH > 0) {
        srcPtr = fallbackSrc.data();
        srcW = fallbackW;
        srcH = fallbackH;
    } else {
        if (outError != nullptr) *outError = "No source image available";
        return false;
    }

    const int32_t rot = ((edCopy.rotationDeg % 360) + 360) % 360;
    const bool swapped = (rot == 90 || rot == 270);
    const int32_t outW = swapped ? srcH : srcW;
    const int32_t outH = swapped ? srcW : srcH;
    std::vector<uint32_t> outRgba(static_cast<size_t>(outW) * static_cast<size_t>(outH));
    if (!NokiaPhotoEditorService::blitTransformedRgba(
            srcPtr, srcW, srcW, srcH,
            outRgba.data(), outW, outW, outH,
            0, 0, outW, outH,
            rot, edCopy.flipH, edCopy.flipV, edCopy.filter, edCopy.brightness
        )) {
        if (outError != nullptr) *outError = "Failed to transform image";
        return false;
    }
    if (!edCopy.overlayText.empty()) {
        NokiaFramebufferRenderer::renderPhotoOverlayText(
            outRgba.data(), outW, outW, outH, 0, 0, outW, outH, edCopy, isRtl
        );
    }
    return NokiaImageCodec::saveJpegToFile(dstPath, outRgba.data(), outW, outW, outH, quality, outError);
}

std::string NokiaOsCore::gpuOpenGlVersion() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (gpuVersionProbed_) {
        return cachedGpuVersion_;
    }
    gpuVersionProbed_ = true;
    NokiaGpuEngine probe;
    if (!probe.isHardwareAvailable()) {
        cachedGpuVersion_ = "Unavailable";
        return cachedGpuVersion_;
    }
    if (probe.initContext(64, 64)) {
        const std::string ver = probe.versionString();
        cachedGpuVersion_ = ver.empty() ? "Unavailable" : ver;
        probe.destroyContext();
    } else {
        cachedGpuVersion_ = "Unavailable";
    }
    return cachedGpuVersion_;
}

std::string NokiaOsCore::telemetrySummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    uint64_t upSec = 0;
    if (initialized_ && bootTimeMs_ > 0) {
        const uint64_t now = halMonotonicMs();
        if (now >= bootTimeMs_) upSec = (now - bootTimeMs_) / 1000ULL;
    }
    const uint8_t bat = hal_.power.get_battery_percent ? hal_.power.get_battery_percent(hal_.user_ctx) : 100;
    std::ostringstream os;
    const auto cam = cameraService_.state();
    const auto radioState = radioService_.playState();
    const auto musState = mediaService_.musicState().playState;
    const auto vidState = mediaService_.videoState().playState;
    auto mediaLabel = [](NokiaMediaState s) -> const char* {
        switch (s) {
            case NOKIA_MEDIA_PLAYING: return "PLAY";
            case NOKIA_MEDIA_PAUSED: return "PAUSE";
            case NOKIA_MEDIA_ERROR: return "ERR";
            default: return "OFF";
        }
    };
    os << "NokiaOS Core (Pure C++20) | HAL: "
       << (hal_.backend_name ? hal_.backend_name : "Unbound")
       << " | Phys: " << activeMetrics_.physicalW << "x" << activeMetrics_.physicalH
       << " @ " << activeMetrics_.densityDpi << "dpi"
       << " | Logical: " << activeMetrics_.logicalW << "x" << activeMetrics_.logicalH
       << " (" << activeMetrics_.scalePercent << "%)"
       << " | Theme: " << themeService_.activeThemeId()
       << " | Conn: " << connectivityService_.statusSummary()
       << " | Settings: " << settingsService_.statusSummary()
       << " | A11y: " << accessibilityService_.statusSummary()
       << " | UI: " << uiEngine_.statusSummary()
       << " | Bat: " << static_cast<int>(bat) << "%"
       << " | Torch: " << (torchOn_ ? "ON" : "OFF")
       << " | Cam: " << (cam.isOpen ? (cam.recording ? "REC" : (cam.frontLens ? "FRONT" : "BACK")) : "OFF")
       << " | Radio: " << (radioState == RadioPlayState::PLAYING ? "LIVE" : (radioState == RadioPlayState::BUFFERING ? "BUF" : "OFF"))
       << " | Music: " << mediaLabel(musState)
       << " | Video: " << mediaLabel(vidState)
       << " | Keys: " << keyCount_
       << " | Up: " << upSec << "s";
    return os.str();
}

void NokiaOsCore::osOnKey(NokiaKeyCode code, bool isLongPress, int32_t repeatCount, bool isRelease, uint64_t nowMs) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (runtime_) {
        runtime_->onKey(code, isLongPress, repeatCount, isRelease, nowMs);
    }
}

void NokiaOsCore::osTick(uint64_t nowMs) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (runtime_) {
        runtime_->tick(nowMs);
    }
}

bool NokiaOsCore::osRenderFramebuffer(uint32_t* rgbaPixels, int32_t stridePixels, int32_t width, int32_t height) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (!runtime_) return false;
    return runtime_->renderFramebuffer(rgbaPixels, stridePixels, width, height);
}

void NokiaOsCore::osOpenTextInput(const TextInputConfig& cfg, std::function<void(const std::string&)> onCommit) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (runtime_) {
        runtime_->openTextInput(cfg, std::move(onCommit));
    }
}

void NokiaOsCore::osSubmitPickedFile(const std::string& path, const std::string& name, const std::string& mime, int32_t sizeKb) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (runtime_) {
        runtime_->submitPickedFile(path, name, mime, sizeKb);
    }
}

void NokiaOsCore::osUpdateHostSurfaceStatus(int32_t mediaState, uint64_t posMs, uint64_t durMs, const std::string& error) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (runtime_) {
        runtime_->updateHostSurfaceStatus(mediaState, posMs, durMs, error);
    }
}

void NokiaOsCore::osBrowserNavigationEvent(const std::string& url, const std::string& title, int32_t progressPct) {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    if (runtime_) {
        runtime_->onBrowserNavigationEvent(url, title, progressPct);
    }
}

NokiaHostSurfaceMode NokiaOsCore::osActiveSurfaceMode() const {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    return runtime_ ? runtime_->activeSurfaceMode() : NOKIA_HOST_SURFACE_NONE;
}

std::string NokiaOsCore::osActiveSurfaceArg() const {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    return runtime_ ? runtime_->activeSurfaceArg() : std::string();
}

bool NokiaOsCore::osIsKeypadLocked() const {
    std::lock_guard<std::mutex> rtLock(runtimeMutex_);
    return runtime_ ? runtime_->isKeypadLocked() : false;
}

NokiaOsRuntime& NokiaOsCore::osRuntime() {
    return *runtime_;
}

const NokiaOsRuntime& NokiaOsCore::osRuntime() const {
    return *runtime_;
}

} // namespace nokia
