#include "NokiaOsCore.hpp"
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

NokiaOsCore::NokiaOsCore(NokiaHalDevice hal) : hal_(hal) {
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

std::string NokiaOsCore::mailInboxUrl() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mailService_.inboxUrl();
}

std::string NokiaOsCore::mailAccountUrl() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mailService_.accountUrl();
}

std::string NokiaOsCore::mailComposeUrl(
    const std::string& to,
    const std::string& subject,
    const std::string& body
) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return mailService_.composeGmailUrl(to, subject, body);
}

bool NokiaOsCore::isTrustedGmailUrl(const std::string& url) const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.mail.is_trusted_origin) {
        return hal_.mail.is_trusted_origin(hal_.user_ctx, url.c_str()) ||
               NokiaMailService::isTrustedGmailUrl(url);
    }
    return NokiaMailService::isTrustedGmailUrl(url);
}

bool NokiaOsCore::hasGoogleSessionCookie(const std::string& rawCookieHeader) const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (hal_.mail.has_session_cookie) {
        return hal_.mail.has_session_cookie(hal_.user_ctx, rawCookieHeader.c_str());
    }
    return NokiaMailService::hasGoogleSessionCookie(rawCookieHeader);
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
    os << "NokiaOS Core (Pure C++20) | HAL: "
       << (hal_.backend_name ? hal_.backend_name : "Unbound")
       << " | Phys: " << activeMetrics_.physicalW << "x" << activeMetrics_.physicalH
       << " @ " << activeMetrics_.densityDpi << "dpi"
       << " | Logical: " << activeMetrics_.logicalW << "x" << activeMetrics_.logicalH
       << " (" << activeMetrics_.scalePercent << "%)"
       << " | Theme: " << themeService_.activeThemeId()
       << " | Conn: " << connectivityService_.statusSummary()
       << " | Bat: " << static_cast<int>(bat) << "%"
       << " | Torch: " << (torchOn_ ? "ON" : "OFF")
       << " | Cam: " << (cam.isOpen ? (cam.recording ? "REC" : (cam.frontLens ? "FRONT" : "BACK")) : "OFF")
       << " | Radio: " << (radioState == RadioPlayState::PLAYING ? "LIVE" : (radioState == RadioPlayState::BUFFERING ? "BUF" : "OFF"))
       << " | Keys: " << keyCount_
       << " | Up: " << upSec << "s";
    return os.str();
}

} // namespace nokia
