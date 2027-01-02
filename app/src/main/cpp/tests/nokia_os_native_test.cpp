#include "../core/NokiaAccessibility.hpp"
#include "../core/NokiaCalculatorService.hpp"
#include "../core/NokiaClipboard.hpp"
#include "../core/NokiaConnectivityService.hpp"
#include "../core/NokiaDisplayEngine.hpp"
#include "../core/NokiaFbIcons.hpp"
#include "../core/NokiaInputService.hpp"
#include "../core/NokiaStrings.hpp"
#include "../core/NokiaLocaleStrings.hpp"
#include "../core/NokiaOsCore.hpp"
#include "../core/NokiaProfileService.hpp"
#include "../core/NokiaRadioService.hpp"
#include "../core/NokiaMediaPlayerService.hpp"
#include "../core/NokiaTextEditor.hpp"
#include "../core/NokiaThemeService.hpp"
#include "../core/NokiaGpuEngine.hpp"
#include "../core/NokiaJvmGlesBinding.hpp"
#include "../core/NokiaFontEngine.hpp"
#include "../core/NokiaGpos.hpp"
#include "../core/NokiaImageCodec.hpp"
#include "../core/NokiaPhotoEditorService.hpp"
#include "../core/NokiaFramebufferRenderer.hpp"
#include "../core/NokiaInputController.hpp"
#include "../core/NokiaOsRuntime.hpp"
#include "../hal/nokia_platform_services.h"
#include "../third_party/sqlite3.h"

#include <algorithm>
#ifdef NDEBUG
#undef NDEBUG
#endif
#include <cassert>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <iostream>
#include <limits>
#include <vector>

namespace {

struct VirtualDisplayState {
    int32_t width = 240;
    int32_t height = 320;
    int32_t dpi = 160;
    int32_t framesPresented = 0;
    uint8_t brightness = 100;
    bool camOpen = false;
    bool camFront = false;
    bool camRec = false;
    bool camRecPaused = false;
    float camZoom = 1.0f;
    NokiaCameraFilter camFilter = NOKIA_CAM_FILTER_NORMAL;
    NokiaCameraWhiteBalance camWb = NOKIA_CAM_WB_AUTO;
    bool camNight = false;
    bool camFlash = false;
    int32_t camPhotos = 0;
    int32_t camVideos = 0;
    bool btEnabled = false;
    bool btScanning = false;
    bool btDiscoverable = false;
    std::string btName = "Nokia 112FE";
    std::string btLastSentPath;
    std::vector<NokiaHalBtDevice> btDevices;
};

int vdispInit(void* ctx, int32_t* outW, int32_t* outH, int32_t* outDpi) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (outW) *outW = st->width;
    if (outH) *outH = st->height;
    if (outDpi) *outDpi = st->dpi;
    return 0;
}

void vdispGetInfo(void* ctx, int32_t* outW, int32_t* outH, int32_t* outDpi) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (outW) *outW = st->width;
    if (outH) *outH = st->height;
    if (outDpi) *outDpi = st->dpi;
}

void vdispPresent(void* ctx, const uint32_t* pixels, int32_t w, int32_t h) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (pixels && w > 0 && h > 0) {
        st->framesPresented++;
    }
}

void vdispBrightness(void* ctx, uint8_t pct) {
    static_cast<VirtualDisplayState*>(ctx)->brightness = pct;
}

uint64_t vtimerMonotonic(void*) {
    static uint64_t tick = 1000ULL;
    tick += 16ULL;
    return tick;
}

bool vcamAvail(void*) { return true; }
bool vcamOpen(void* ctx, bool front) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    st->camOpen = true;
    st->camFront = front;
    return true;
}
void vcamClose(void* ctx) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    st->camOpen = false;
    st->camRec = false;
    st->camRecPaused = false;
}
bool vcamCapture(void* ctx, const char* path) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!st->camOpen || !path || !path[0]) return false;
    st->camPhotos++;
    return true;
}
bool vcamStartRec(void* ctx, const char* path) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!st->camOpen || !path || !path[0]) return false;
    st->camRec = true;
    st->camRecPaused = false;
    return true;
}
bool vcamStopRec(void* ctx) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (st->camRec) st->camVideos++;
    st->camRec = false;
    st->camRecPaused = false;
    return true;
}
bool vcamPauseRec(void* ctx, bool paused) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!st->camOpen || !st->camRec) return false;
    st->camRecPaused = paused;
    return true;
}
void vcamZoom(void* ctx, float z) { static_cast<VirtualDisplayState*>(ctx)->camZoom = z; }
bool vcamSwitch(void* ctx, bool front) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!st->camOpen) return false;
    st->camFront = front;
    return true;
}
void vcamFilter(void* ctx, NokiaCameraFilter f) { static_cast<VirtualDisplayState*>(ctx)->camFilter = f; }
void vcamWb(void* ctx, NokiaCameraWhiteBalance wb) { static_cast<VirtualDisplayState*>(ctx)->camWb = wb; }
void vcamNight(void* ctx, bool n) { static_cast<VirtualDisplayState*>(ctx)->camNight = n; }
void vcamFlash(void* ctx, bool f) { static_cast<VirtualDisplayState*>(ctx)->camFlash = f; }

bool vbtAvail(void*) { return true; }
bool vbtEnabled(void* ctx) { return static_cast<VirtualDisplayState*>(ctx)->btEnabled; }
bool vbtSetEnabled(void* ctx, bool en) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    st->btEnabled = en;
    if (!en) {
        st->btScanning = false;
        for (auto& d : st->btDevices) d.connected = false;
    }
    return true;
}
bool vbtDiscoverable(void* ctx, bool disc, uint32_t) {
    static_cast<VirtualDisplayState*>(ctx)->btDiscoverable = disc;
    return true;
}
bool vbtSetName(void* ctx, const char* name) {
    if (!name || !name[0]) return false;
    static_cast<VirtualDisplayState*>(ctx)->btName = name;
    return true;
}
bool vbtStartScan(void* ctx) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!st->btEnabled) return false;
    st->btScanning = true;
    return true;
}
void vbtStopScan(void* ctx) { static_cast<VirtualDisplayState*>(ctx)->btScanning = false; }
bool vbtIsScanning(void* ctx) { return static_cast<VirtualDisplayState*>(ctx)->btScanning; }
int32_t vbtGetDevices(void* ctx, NokiaHalBtDevice* outDevices, int32_t maxCount) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!outDevices || maxCount <= 0) return 0;
    int32_t n = 0;
    for (const auto& d : st->btDevices) {
        if (n >= maxCount) break;
        outDevices[n++] = d;
    }
    return n;
}
bool vbtPair(void* ctx, const char* addr) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!addr) return false;
    for (auto& d : st->btDevices) {
        if (std::strcmp(d.addr, addr) == 0) {
            d.paired = true;
            return true;
        }
    }
    return false;
}
bool vbtUnpair(void* ctx, const char* addr) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!addr) return false;
    for (auto& d : st->btDevices) {
        if (std::strcmp(d.addr, addr) == 0) {
            d.paired = false;
            d.connected = false;
            return true;
        }
    }
    return false;
}
bool vbtConnect(void* ctx, const char* addr) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!addr || !st->btEnabled) return false;
    for (auto& d : st->btDevices) {
        if (std::strcmp(d.addr, addr) == 0 && d.paired) {
            d.connected = true;
            return true;
        }
    }
    return false;
}
void vbtDisconnect(void* ctx, const char* addr) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!addr) return;
    for (auto& d : st->btDevices) {
        if (std::strcmp(d.addr, addr) == 0) d.connected = false;
    }
}
bool vbtSendFile(void* ctx, const char* addr, const char* path) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (!addr || !path || !path[0] || !st->btEnabled) return false;
    st->btLastSentPath = path;
    return true;
}

NokiaHalDevice makeVirtualHal(VirtualDisplayState& state, bool withCamera = false, bool withBluetooth = false) {
    NokiaHalDevice dev{};
    dev.backend_name = "Virtual-Linux-Test-HAL";
    dev.user_ctx = &state;
    dev.display.init = vdispInit;
    dev.display.get_info = vdispGetInfo;
    dev.display.present_rgba = vdispPresent;
    dev.display.set_brightness = vdispBrightness;
    dev.timer.monotonic_ms = vtimerMonotonic;
    if (withCamera) {
        dev.camera.is_available = vcamAvail;
        dev.camera.open = vcamOpen;
        dev.camera.close = vcamClose;
        dev.camera.capture_photo = vcamCapture;
        dev.camera.start_recording = vcamStartRec;
        dev.camera.stop_recording = vcamStopRec;
        dev.camera.pause_recording = vcamPauseRec;
        dev.camera.set_zoom = vcamZoom;
        dev.camera.switch_lens = vcamSwitch;
        dev.camera.set_filter = vcamFilter;
        dev.camera.set_white_balance = vcamWb;
        dev.camera.set_night_mode = vcamNight;
        dev.camera.set_flash = vcamFlash;
    }
    if (withBluetooth) {
        dev.bluetooth.is_available = vbtAvail;
        dev.bluetooth.is_enabled = vbtEnabled;
        dev.bluetooth.set_enabled = vbtSetEnabled;
        dev.bluetooth.set_discoverable = vbtDiscoverable;
        dev.bluetooth.set_name = vbtSetName;
        dev.bluetooth.start_scan = vbtStartScan;
        dev.bluetooth.stop_scan = vbtStopScan;
        dev.bluetooth.is_scanning = vbtIsScanning;
        dev.bluetooth.get_devices = vbtGetDevices;
        dev.bluetooth.pair_device = vbtPair;
        dev.bluetooth.unpair_device = vbtUnpair;
        dev.bluetooth.connect_device = vbtConnect;
        dev.bluetooth.disconnect_device = vbtDisconnect;
        dev.bluetooth.send_file = vbtSendFile;
    }
    return dev;
}

} // namespace

int main() {
    VirtualDisplayState vdisp;
    nokia::NokiaOsCore core(makeVirtualHal(vdisp));

    core.initialize(480, 640, 240);
    assert(core.lifecycleState() == nokia::OsLifecycleState::READY);

    auto adaptive = core.resolveAppViewport(128, 160, nokia::ScaleMode::ADAPTIVE);
    assert(adaptive.physicalW == 480 && adaptive.physicalH == 640);
    assert(adaptive.logicalW >= 128 && adaptive.logicalH >= 160);

    auto integer = core.resolveAppViewport(128, 160, nokia::ScaleMode::INTEGER);
    assert(integer.vpW == 384 && integer.vpH == 480);
    assert(integer.scalePercent == 300);

    core.setPhysicalDisplay(800, 480, 200);
    auto fit = core.resolveAppViewport(240, 320, nokia::ScaleMode::ASPECT_FIT);
    assert(fit.vpW == 360 && fit.vpH == 480);

    core.pushKey(NOKIA_KEY_UP, true);
    core.pushKey(NOKIA_KEY_SELECT, true);
    NokiaHalKeyEvent ev{};
    assert(core.pollKey(ev) && ev.code == NOKIA_KEY_UP && ev.pressed);
    assert(core.pollKey(ev) && ev.code == NOKIA_KEY_SELECT && ev.pressed);
    assert(!core.pollKey(ev));
    assert(core.totalKeyEvents() == 2);

    std::vector<uint32_t> fb(static_cast<size_t>(800) * 480, 0U);
    core.renderAdaptiveCanvas(fb.data(), 800, 800, 480, 240, 320, nokia::ScaleMode::ADAPTIVE, 5);
    assert(vdisp.framesPresented == 1);

    assert(!core.isTorchOn());
    core.setTorch(true);
    assert(core.isTorchOn());
    assert(!core.toggleTorch());
    assert(!core.isTorchOn());
    core.setTorch(true);
    core.shutdownCleanly();
    assert(!core.isTorchOn());

    // Universal Clipboard (Embedded Linux provider + core policy)
    nokia::NokiaClipboard clipboard;
    clipboard.setProvider(nokia_linux_clipboard_ops());
    assert(!clipboard.hasText());
    assert(clipboard.pasteText().status == NOKIA_SVC_EMPTY);
    assert(clipboard.copyUrl("javascript:alert(1)").status == NOKIA_SVC_INVALID_ARG);
    assert(clipboard.copyUrl("https://nokia.example/docs").ok());
    const uint64_t gen1 = clipboard.generation();
    assert(clipboard.copyUrl("https://nokia.example/docs").ok());
    assert(clipboard.generation() == gen1); // redundant write suppressed
    assert(clipboard.readText().text == "https://nokia.example/docs");
    assert(clipboard.copyText("नमस्ते Nokia 👨‍👩‍👧‍👦", false).ok());
    assert(clipboard.readText().text == "नमस्ते Nokia 👨‍👩‍👧‍👦");
    assert(clipboard.clear().ok());
    assert(!clipboard.hasText());

    // Universal Text Editor (graphemes, multiline, selection, clipboard, undo/redo)
    nokia::NokiaTextEditor editor("Line1\nनमस्ते 🚀\nLine3");
    editor.moveHome(false);
    editor.selectLineAtCaret();
    assert(editor.selectedText() == "Line3");
    assert(editor.cut(clipboard).ok());
    assert(editor.text() == "Line1\nनमस्ते 🚀\n");
    assert(editor.undo());
    assert(editor.text() == "Line1\nनमस्ते 🚀\nLine3");
    assert(editor.redo());
    assert(editor.paste(clipboard).ok());
    assert(editor.text() == "Line1\nनमस्ते 🚀\nLine3");

    // Verify ZWJ family emoji stays intact as one grapheme boundary step
    nokia::NokiaTextEditor emojiEd("A👨‍👩‍👧‍👦B");
    emojiEd.moveLeft(false); // before B
    emojiEd.moveLeft(true);  // selects entire family emoji
    assert(emojiEd.selectedText() == "👨‍👩‍👧‍👦");

    // Accessibility config clamping, gating & telemetry directly on NokiaOsCore
    NokiaA11yConfig raw{};
    raw.high_contrast_focus = true;
    raw.pointer_speed = 99.0f;
    raw.text_scale = 0.2f;
    raw.long_press_ms = 50;
    raw.key_repeat_ms = 900;
    raw.announcements_enabled = true;
    raw.tts_enabled = false;
    const auto clamped = core.a11ySetConfig(raw);
    assert(clamped.high_contrast_focus);
    assert(std::fabs(clamped.pointer_speed - 3.0f) < 0.01f);
    assert(std::fabs(clamped.text_scale - 0.85f) < 0.01f);
    assert(clamped.long_press_ms == 250u);
    assert(clamped.key_repeat_ms == 300u);
    assert(core.a11yShouldAnnounce("Focus moved"));
    assert(!core.a11yShouldSpeak("Focus moved"));
    assert(core.a11yAnnounce("Focus moved") == NOKIA_SVC_UNSUPPORTED || core.a11yAnnounce("Focus moved") == NOKIA_SVC_OK);
    assert(core.a11yLastAnnouncement() == "Focus moved");
    assert(core.telemetrySummary().find("A11y: HC/Ann/NoTTS/3.0x") != std::string::npos);

    // Standby hardware key (DPAD_UP long-press) toggles torch via Nokia S40 OS Core + HAL
    assert(core.handleStandbyKey(NOKIA_KEY_UP, true));
    assert(core.isTorchOn());
    assert(core.handleStandbyKey(NOKIA_KEY_UP, true));
    assert(!core.isTorchOn());
    assert(!core.handleStandbyKey(NOKIA_KEY_UP, false));

    // Nokia S40 OS SMTP Email Service
    assert(core.mailMode() == NOKIA_MAIL_MODE_SMTP);
    assert(!core.isMailSmtpConfigured());
    assert(nokia::NokiaMailService::defaultPortForSecurity(NOKIA_SMTP_SEC_STARTTLS) == 587);
    assert(nokia::NokiaMailService::defaultPortForSecurity(NOKIA_SMTP_SEC_SSL_TLS) == 465);
    assert(nokia::NokiaMailService::defaultPortForSecurity(NOKIA_SMTP_SEC_NONE) == 25);
    assert(nokia::NokiaMailService::isValidEmailAddress("user@example.com"));
    assert(!nokia::NokiaMailService::isValidEmailAddress("bad\r\nuser@example.com"));
    assert(!nokia::NokiaMailService::isValidEmailAddress("not-an-email"));
    assert(nokia::NokiaMailService::isValidSmtpHost("smtp.example.com"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("https://smtp.example.com"));
    assert(nokia::NokiaMailService::isValidSmtpHost("192.168.1.10"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("999999999999999.1.1.1"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("256.1.1.1"));
    assert(nokia::NokiaMailService::isValidSmtpHost("[::1]"));
    assert(nokia::NokiaMailService::isValidSmtpHost("[2001:db8::1]"));
    assert(nokia::NokiaMailService::isValidSmtpHost("[::ffff:192.0.2.1]"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("[:.]"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("[:::::]"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("[1::2::3]"));
    assert(!nokia::NokiaMailService::isValidSmtpHost("[12345::1]"));
    assert(nokia::NokiaMailService::sanitizeHeaderValue("Hi\r\nBcc: evil@x.com") == "Hi  Bcc: evil@x.com");
    assert(nokia::NokiaMailService::sanitizeHeaderValue("A\tB\x07" "C\x7F" "D") == "A B C D");
    const std::string utf8Mail = nokia::NokiaMailService::buildRfc5322Message(
        "a@example.com", "अमन", "b@example.com", "नमस्ते", "Body", ""
    );
    assert(utf8Mail.find("From: =?UTF-8?B?") != std::string::npos);
    assert(utf8Mail.find("Subject: =?UTF-8?B?") != std::string::npos);
    assert(nokia::NokiaMailService::dotStuffBody(".dotline\nplain\r\n..double") == "..dotline\r\nplain\r\n...double");
    assert(nokia::NokiaMailService::parseSmtpReplyCode("250-PIPELINING") == 250);
    assert(nokia::NokiaMailService::isSmtpMultiLineContinuation("250-PIPELINING"));
    assert(nokia::NokiaMailService::parseSmtpReplyCode("250 OK") == 250);
    assert(!nokia::NokiaMailService::isSmtpMultiLineContinuation("250 OK"));
    nokia::NokiaSmtpConfig smtpCfg;
    smtpCfg.senderEmail = "me@example.com";
    smtpCfg.senderName = "Nokia User";
    smtpCfg.smtpHost = "smtp.example.com";
    smtpCfg.smtpPort = 587;
    smtpCfg.security = NOKIA_SMTP_SEC_STARTTLS;
    smtpCfg.username = "me@example.com";
    core.setMailSmtpConfig(smtpCfg);
    assert(core.isMailSmtpConfigured());
    const std::string rfcMsg = core.mailBuildRfc5322(
        "me@example.com", "Nokia User", "friend@example.com",
        "Hello\r\nWorld", ".First line\nSecond", "Wed, 30 Dec 2026 06:00:00 +0000"
    );
    assert(rfcMsg.find("From: \"Nokia User\" <me@example.com>\r\n") != std::string::npos);
    assert(rfcMsg.find("Subject: Hello  World\r\n") != std::string::npos);
    assert(rfcMsg.find("\r\n\r\n..First line\r\nSecond") != std::string::npos);

    // Media & Camera HAL unbound defaults stay safe without crashes
    assert(core.mediaState() == NOKIA_MEDIA_IDLE);
    assert(!core.mediaOpen("/nonexistent/clip.mp4", NOKIA_MEDIA_VIDEO));
    assert(!core.mediaPlay());
    assert(!core.cameraAvailable());
    assert(!core.cameraOpen(false));
    assert(!core.cameraCapturePhoto("/tmp/photo.jpg"));

    // Nokia S40 OS Camera & Video Recorder service with bound HAL
    VirtualDisplayState camHw;
    nokia::NokiaOsCore camCore(makeVirtualHal(camHw, true));
    camCore.initialize(480, 640, 240);
    assert(camCore.cameraAvailable());
    assert(camCore.cameraOpen(false, NOKIA_CAMERA_STILL));
    assert(camCore.cameraState().isOpen && !camCore.cameraState().frontLens);
    assert(std::fabs(camCore.cameraAdjustZoom(0.5f) - 1.5f) < 0.01f);
    assert(std::fabs(camCore.cameraSetZoom(9.0f) - 4.0f) < 0.01f);
    assert(std::fabs(camHw.camZoom - 4.0f) < 0.01f);
    assert(camCore.handleCameraKey(NOKIA_KEY_NUM_0) == nokia::CameraKeyAction::LENS_SWITCHED);
    assert(camCore.cameraState().frontLens && camHw.camFront);
    assert(camCore.handleCameraKey(NOKIA_KEY_NUM_1) == nokia::CameraKeyAction::NIGHT_MODE_TOGGLED);
    assert(camCore.cameraState().nightMode && camHw.camNight);
    assert(camCore.handleCameraKey(NOKIA_KEY_NUM_2) == nokia::CameraKeyAction::FILTER_CHANGED);
    assert(camCore.cameraState().filter == NOKIA_CAM_FILTER_GREYSCALE && camHw.camFilter == NOKIA_CAM_FILTER_GREYSCALE);
    assert(camCore.handleCameraKey(NOKIA_KEY_NUM_3) == nokia::CameraKeyAction::GRID_TOGGLED);
    assert(camCore.cameraState().gridEnabled);
    assert(camCore.handleCameraKey(NOKIA_KEY_SELECT) == nokia::CameraKeyAction::TRIGGER_SHUTTER);
    assert(camCore.cameraCapturePhoto("/tmp/nokia_cam.jpg"));
    assert(camCore.cameraState().photosCaptured == 1U && camHw.camPhotos == 1);

    assert(camCore.cameraSetMode(NOKIA_CAMERA_VIDEO));
    assert(camCore.handleCameraKey(NOKIA_KEY_SELECT) == nokia::CameraKeyAction::TRIGGER_VIDEO_TOGGLE);
    assert(camCore.cameraStartRecording("/tmp/nokia_vid.mp4"));
    assert(camCore.cameraState().recording && !camCore.cameraState().recordingPaused && camHw.camRec);
    assert(camCore.cameraPauseRecording(true));
    assert(camCore.cameraState().recordingPaused && camHw.camRecPaused);
    assert(camCore.cameraPauseRecording(false));
    assert(!camCore.cameraState().recordingPaused && !camHw.camRecPaused);
    assert(camCore.cameraStopRecording());
    assert(!camCore.cameraState().recording && !camCore.cameraState().recordingPaused && camCore.cameraState().videosRecorded == 1U && camHw.camVideos == 1);
    camCore.cameraClose();
    assert(!camCore.cameraState().isOpen && !camHw.camOpen);

    // Nokia S40 OS File Manager Service (Pure C++20)
    const std::filesystem::path tmpPhone = std::filesystem::temp_directory_path() / "nokia_os_fm_test_phone";
    const std::filesystem::path tmpSd = std::filesystem::temp_directory_path() / "nokia_os_fm_test_sd";
    std::error_code ec;
    std::filesystem::remove_all(tmpPhone, ec);
    std::filesystem::remove_all(tmpSd, ec);

    core.fsSetStorageRoot(nokia::NokiaStorageVolume::PHONE, tmpPhone.string(), true);
    core.fsSetStorageRoot(nokia::NokiaStorageVolume::MEMORY_CARD, tmpSd.string(), true);
    assert(core.fsIsStorageMounted(nokia::NokiaStorageVolume::PHONE));
    assert(core.fsIsStorageMounted(nokia::NokiaStorageVolume::MEMORY_CARD));

    // Traversal & built-in root folder protections
    assert(nokia::NokiaFileManagerService::normalizeRelPath("../secret/docs//") == "secret/docs");
    assert(nokia::NokiaFileManagerService::isBuiltInFolder("Apps"));
    assert(!nokia::NokiaFileManagerService::isBuiltInFolder("Apps/Sub"));
    std::string dummyOut;
    assert(!core.fsRenameEntry(nokia::NokiaStorageVolume::PHONE, "Apps", "Hacked", dummyOut));
    assert(!core.fsDeleteEntry(nokia::NokiaStorageVolume::PHONE, "Apps"));

    // Create folder at root AND nested folder inside it
    std::string workDirRel;
    assert(core.fsCreateFolder(nokia::NokiaStorageVolume::PHONE, "", "Work", workDirRel));
    assert(workDirRel == "Work");
    std::string subDirRel;
    assert(core.fsCreateFolder(nokia::NokiaStorageVolume::PHONE, "Work", "Invoices", subDirRel));
    assert(subDirRel == "Work/Invoices");

    // Write file inside nested folder
    std::string noteRel;
    assert(core.fsWriteTextFile(nokia::NokiaStorageVolume::PHONE, "Work/Invoices", "bill.txt", "Nokia 112", noteRel));
    assert(noteRel == "Work/Invoices/bill.txt");

    // List root should include Work alongside built-in folders
    const auto rootEntries = core.fsListEntries(nokia::NokiaStorageVolume::PHONE, "", nokia::FileSortOrder::NAME);
    bool foundWork = false;
    for (const auto& e : rootEntries) {
        if (e.name == "Work" && e.isDirectory) foundWork = true;
    }
    assert(foundWork);

    // Rename & collision check
    std::string renamedNote;
    assert(core.fsRenameEntry(nokia::NokiaStorageVolume::PHONE, noteRel, "invoice.txt", renamedNote));
    assert(renamedNote == "Work/Invoices/invoice.txt");

    // Clipboard Copy -> Paste onto SD Card root
    core.fsSetClipboard(nokia::FileClipboardOp::COPY, nokia::NokiaStorageVolume::PHONE, renamedNote, "invoice.txt", false);
    assert(core.fsClipboard().hasItem());
    std::string pastedOnSd;
    assert(core.fsPasteClipboard(nokia::NokiaStorageVolume::MEMORY_CARD, "", pastedOnSd));
    assert(pastedOnSd == "invoice.txt");
    assert(core.fsClipboard().hasItem()); // Copy stays in clipboard

    // Clipboard Move -> Paste into Others (clears clipboard)
    core.fsSetClipboard(nokia::FileClipboardOp::MOVE, nokia::NokiaStorageVolume::MEMORY_CARD, pastedOnSd, "invoice.txt", false);
    std::string movedToOthers;
    assert(core.fsPasteClipboard(nokia::NokiaStorageVolume::PHONE, "Others", movedToOthers));
    assert(movedToOthers == "Others/invoice.txt");
    assert(!core.fsClipboard().hasItem());

    // Cannot move a directory into itself
    assert(!core.fsMoveEntry(nokia::NokiaStorageVolume::PHONE, "Work", nokia::NokiaStorageVolume::PHONE, "Work/Invoices", dummyOut));

    // OS-level 32 MB JAR validation policy
    assert(nokia::NokiaOsCore::fsValidateJarSize(0ULL) == nokia::JarValidationStatus::MISSING_OR_EMPTY);
    assert(nokia::NokiaOsCore::fsValidateJarSize(1024ULL) == nokia::JarValidationStatus::OK);
    assert(nokia::NokiaOsCore::fsValidateJarSize(nokia::NokiaFileManagerService::kMaxJarFileBytes) == nokia::JarValidationStatus::OK);
    assert(nokia::NokiaOsCore::fsValidateJarSize(nokia::NokiaFileManagerService::kMaxJarFileBytes + 1ULL) == nokia::JarValidationStatus::TOO_LARGE);
    const std::filesystem::path badExtPath = tmpPhone / "notajar.txt";
    std::string badExtRel;
    assert(core.fsWriteTextFile(nokia::NokiaStorageVolume::PHONE, "", "notajar.txt", "hello", badExtRel));
    assert(nokia::NokiaOsCore::fsValidateJarFile(badExtPath.string()) == nokia::JarValidationStatus::NOT_A_JAR);
    assert(nokia::NokiaOsCore::fsValidateJarFile((tmpPhone / "missing.jar").string()) == nokia::JarValidationStatus::MISSING_OR_EMPTY);

    // Delete custom folder recursively
    assert(core.fsDeleteEntry(nokia::NokiaStorageVolume::PHONE, "Work"));
    std::filesystem::remove_all(tmpPhone, ec);
    std::filesystem::remove_all(tmpSd, ec);

    // Nokia S40 OS Telephony, SIM, MMI/USSD & SMS/MMS Service (Pure C++20)
    assert(nokia::NokiaOsCore::telNormalizePhoneNumber(" +91 98765 43210 ") == "+919876543210");
    assert(nokia::NokiaOsCore::telIsEmergencyNumber("112"));
    assert(!nokia::NokiaOsCore::telIsEmergencyNumber("9876543210"));
    assert(nokia::NokiaOsCore::telIsInternationalNumber("+44123456"));
    assert(nokia::NokiaOsCore::telIsInternationalNumber("0044123456"));
    assert(!nokia::NokiaOsCore::telIsInternationalNumber("9876543210"));

    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("112", false, nokia::NokiaSimState::ABSENT, true, true, true, true, false)
           == nokia::CallAuthResult::ALLOW_EMERGENCY);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("98765", true, nokia::NokiaSimState::READY, false, false, false, false, true)
           == nokia::CallAuthResult::ERR_FLIGHT_MODE);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("98765", false, nokia::NokiaSimState::PUK_LOCKED, false, false, false, false, true)
           == nokia::CallAuthResult::ERR_PUK_LOCKED);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("98765", false, nokia::NokiaSimState::PIN_LOCKED, false, false, false, false, true)
           == nokia::CallAuthResult::ERR_PIN_LOCKED);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("98765", false, nokia::NokiaSimState::ABSENT, false, false, false, false, true)
           == nokia::CallAuthResult::ERR_NO_SIM);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("+9199999", false, nokia::NokiaSimState::READY, false, false, true, false, true)
           == nokia::CallAuthResult::ERR_BARRED_INTERNATIONAL);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("98765", false, nokia::NokiaSimState::READY, false, false, false, true, false)
           == nokia::CallAuthResult::ERR_FIXED_DIALLING);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("*#06#", false, nokia::NokiaSimState::READY, false, false, false, false, true)
           == nokia::CallAuthResult::ERR_MMI_COMMAND);
    assert(nokia::NokiaOsCore::telEvaluateCallPolicy("98765", false, nokia::NokiaSimState::READY, false, false, false, true, true)
           == nokia::CallAuthResult::ALLOW);

    const auto imeiMmi = nokia::NokiaOsCore::telParseMmiCommand(" *#06# ");
    assert(imeiMmi.type == nokia::MmiCommandType::SHOW_IMEI);
    const auto pukMmi = nokia::NokiaOsCore::telParseMmiCommand("**05*12345678*1111*1111#");
    assert(pukMmi.type == nokia::MmiCommandType::UNBLOCK_PIN_PUK && pukMmi.arg1 == "12345678" && pukMmi.arg2 == "1111");
    const auto divertMmi = nokia::NokiaOsCore::telParseMmiCommand("**21*9876543210#");
    assert(divertMmi.type == nokia::MmiCommandType::ACTIVATE_DIVERT_ALL && divertMmi.arg1 == "9876543210");
    const auto ussdMmi = nokia::NokiaOsCore::telParseMmiCommand("*121#");
    assert(ussdMmi.type == nokia::MmiCommandType::USSD_CODE && ussdMmi.arg1 == "*121#");

    assert(nokia::NokiaOsCore::telIsGsm7Text("Hello €!"));
    assert(!nokia::NokiaOsCore::telIsGsm7Text("नमस्ते"));
    const auto gsmSingle = nokia::NokiaOsCore::telCalculateSmsSegments("A€");
    assert(!gsmSingle.isUnicode && gsmSingle.parts == 1 && gsmSingle.unitCount == 3 && gsmSingle.remainingInPart == 157);
    const auto gsmMulti = nokia::NokiaOsCore::telCalculateSmsSegments(std::string(161, 'a'));
    assert(!gsmMulti.isUnicode && gsmMulti.parts == 2 && gsmMulti.multiPartLimit == 153);
    const auto uniSeg = nokia::NokiaOsCore::telCalculateSmsSegments("नमस्ते");
    assert(uniSeg.isUnicode && uniSeg.parts == 1 && uniSeg.singlePartLimit == 70);
    assert(nokia::NokiaOsCore::telEstimateMmsSizeKb("Hi", "Body", 50) == 51);
    const std::string vc = nokia::NokiaOsCore::telBuildVCard21("Aman", "98765", "11223", "a@b.c");
    assert(vc.find("FN:Aman") != std::string::npos && vc.find("TEL;WORK:11223") != std::string::npos);

    // In-call DTMF digit buffering
    assert(nokia::NokiaOsCore::telIsValidDtmfChar('1'));
    assert(nokia::NokiaOsCore::telIsValidDtmfChar('*'));
    assert(nokia::NokiaOsCore::telIsValidDtmfChar('#'));
    assert(!nokia::NokiaOsCore::telIsValidDtmfChar('A'));
    std::string dtmf = nokia::NokiaOsCore::telAppendDtmfDigit("", '1');
    dtmf = nokia::NokiaOsCore::telAppendDtmfDigit(dtmf, '2');
    dtmf = nokia::NokiaOsCore::telAppendDtmfDigit(dtmf, '#');
    assert(dtmf == "12#");
    dtmf = nokia::NokiaOsCore::telBackspaceDtmfDigit(dtmf);
    assert(dtmf == "12");
    dtmf = nokia::NokiaOsCore::telBackspaceDtmfDigit("1");
    assert(dtmf.empty());
    assert(nokia::NokiaOsCore::telBackspaceDtmfDigit("").empty());
    std::string longDtmf;
    for (int i = 0; i < 40; ++i) {
        longDtmf = nokia::NokiaOsCore::telAppendDtmfDigit(longDtmf, '5');
    }
    assert(longDtmf.size() == nokia::NokiaTelephonyService::kMaxDtmfLength);

    // Nokia S40 OS Sandbox Permission Engine (Pure C++20)
    assert(nokia::NokiaOsCore::permSupportsOneTime(nokia::NokiaSandboxPermission::CAMERA));
    assert(nokia::NokiaOsCore::permSupportsOneTime(nokia::NokiaSandboxPermission::MICROPHONE));
    assert(nokia::NokiaOsCore::permSupportsOneTime(nokia::NokiaSandboxPermission::LOCATION));
    assert(!nokia::NokiaOsCore::permSupportsOneTime(nokia::NokiaSandboxPermission::INTERNET));
    assert(nokia::NokiaOsCore::permNextDecisionCycle(nokia::NokiaPermissionDecision::ASK_EVERY_TIME)
           == nokia::NokiaPermissionDecision::WHILE_USING);
    assert(nokia::NokiaOsCore::permNextDecisionCycle(nokia::NokiaPermissionDecision::WHILE_USING)
           == nokia::NokiaPermissionDecision::DONT_ALLOW);
    assert(nokia::NokiaOsCore::permNextDecisionCycle(nokia::NokiaPermissionDecision::DONT_ALLOW)
           == nokia::NokiaPermissionDecision::ASK_EVERY_TIME);
    assert(nokia::NokiaOsCore::permMapMidpToken("javax.microedition.io.Connector.http")
           == static_cast<int32_t>(nokia::NokiaSandboxPermission::INTERNET));
    const auto declared = nokia::NokiaOsCore::permDeclaredFromManifest(
        "MIDlet-Name: Demo\r\n"
        "MIDlet-Permissions: javax.microedition.io.Connector.http, javax.microedition.io.Connector.file.read\r\n"
        "MIDlet-Permissions-Opt: javax.wireless.messaging.sms.send\r\n"
    );
    assert(declared.size() == 3);
    assert(declared[0] == static_cast<int32_t>(nokia::NokiaSandboxPermission::INTERNET));
    assert(declared[1] == static_cast<int32_t>(nokia::NokiaSandboxPermission::FILE_ACCESS));
    assert(declared[2] == static_cast<int32_t>(nokia::NokiaSandboxPermission::SMS));
    core.permSetSessionGrant("app1", static_cast<int32_t>(nokia::NokiaSandboxPermission::CAMERA), true);
    assert(core.permHasSessionGrant("app1", static_cast<int32_t>(nokia::NokiaSandboxPermission::CAMERA)));
    core.permClearSessionForApp("app1");
    assert(!core.permHasSessionGrant("app1", static_cast<int32_t>(nokia::NokiaSandboxPermission::CAMERA)));

    // Nokia S40 OS CLDC 1.1 / MIDP 2.0 JVM Core & Interpreter (Pure C++20)
    assert(nokia::NokiaOsCore::jvmCountMethodArgs("(ILjava/lang/String;[J)V") == 3);
    const auto argTypes = nokia::NokiaOsCore::jvmMethodArgTypes("(ILjava/lang/String;[[D)Z");
    assert(argTypes.size() == 3 && argTypes[0] == "I" && argTypes[1] == "Ljava/lang/String;" && argTypes[2] == "[[D");
    assert(nokia::NokiaOsCore::jvmMethodReturnType("(II)J") == "J");
    assert(nokia::NokiaOsCore::jvmMidpKeyToGameAction(-1) == 1);
    assert(nokia::NokiaOsCore::jvmMidpKeyToGameAction(53) == 8);
    assert(nokia::NokiaOsCore::jvmMidpGameActionToKeyCode(8) == -5);
    assert(nokia::NokiaOsCore::jvmMidpKeyName(-6) == "SOFT1");
    assert(nokia::NokiaOsCore::jvmHostSuperClass("com/nokia/mid/ui/FullCanvas") == "javax/microedition/lcdui/Canvas");
    assert(nokia::NokiaOsCore::jvmHostSuperClass("unknown/Class").empty());

    // Build minimal class with static add(II)I and divZero(II)I plus parse anti-OOM rejection
    {
        auto pushU2 = [](std::vector<uint8_t>& b, uint16_t v) {
            b.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
            b.push_back(static_cast<uint8_t>(v & 0xFF));
        };
        auto pushU4 = [](std::vector<uint8_t>& b, uint32_t v) {
            b.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
            b.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
            b.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
            b.push_back(static_cast<uint8_t>(v & 0xFF));
        };
        auto pushUtf8 = [&](std::vector<uint8_t>& b, const std::string& s) {
            b.push_back(1);
            pushU2(b, static_cast<uint16_t>(s.size()));
            b.insert(b.end(), s.begin(), s.end());
        };
        std::vector<uint8_t> cls;
        pushU4(cls, 0xCAFEBABEu);
        pushU2(cls, 0); // minor
        pushU2(cls, 49); // major
        pushU2(cls, 8); // cp_count = 7 entries + 1
        pushUtf8(cls, "com/test/NativeCalc"); // 1
        cls.push_back(7); pushU2(cls, 1);     // 2: Class this
        pushUtf8(cls, "java/lang/Object");    // 3
        cls.push_back(7); pushU2(cls, 3);     // 4: Class super
        pushUtf8(cls, "add");                 // 5
        pushUtf8(cls, "(II)I");               // 6
        pushUtf8(cls, "Code");                // 7
        pushU2(cls, 0x0021); // public super
        pushU2(cls, 2);      // this_class
        pushU2(cls, 4);      // super_class
        pushU2(cls, 0);      // interfaces
        pushU2(cls, 0);      // fields
        pushU2(cls, 1);      // methods
        pushU2(cls, 0x0009); // public static
        pushU2(cls, 5);      // name "add"
        pushU2(cls, 6);      // desc "(II)I"
        pushU2(cls, 1);      // attributes count
        pushU2(cls, 7);      // "Code"
        const std::vector<uint8_t> codeBytes = { 0x1Au, 0x1Bu, 0x60u, 0xACu }; // iload_0, iload_1, iadd, ireturn
        const size_t attrLenOffset = cls.size();
        pushU4(cls, static_cast<uint32_t>(12u + codeBytes.size()));
        pushU2(cls, 2); // max_stack
        pushU2(cls, 2); // max_locals
        pushU4(cls, static_cast<uint32_t>(codeBytes.size()));
        cls.insert(cls.end(), codeBytes.begin(), codeBytes.end());
        pushU2(cls, 0); // exception table len
        pushU2(cls, 0); // code attrs
        pushU2(cls, 0); // class attrs

        nokia::JvmClassFile parsed;
        std::string parseErr;
        assert(nokia::NokiaJvmCore::parseClassFile(cls.data(), cls.size(), parsed, parseErr));
        assert(parsed.name == "com/test/NativeCalc");
        assert(parsed.superName == "java/lang/Object");
        const auto serialized = nokia::NokiaJvmCore::serializeClassFile(parsed);
        assert(serialized.size() > 8 && serialized[0] == 'N' && serialized[1] == 'J' && serialized[2] == 'C' && serialized[3] == 'F');

        // Execute add(19, 23) == 42 directly in pure C++20 NokiaJvmInterpreter via INokiaJvmHost
        struct TestJvmHost final : nokia::INokiaJvmHost {
            const nokia::JvmClassFile* target = nullptr;
            const nokia::JvmClassFile* loadClass(const std::string& internalName) override {
                return (target && target->name == internalName) ? target : nullptr;
            }
            bool isSubclassOf(const std::string& subName, const std::string& superName) override {
                return subName == superName || superName == "java/lang/Object";
            }
            nokia::JvmHostCallResult invokeHostMethod(
                const std::string&, const std::string&, const std::string&,
                const nokia::JvmValue&, const std::vector<nokia::JvmValue>&, bool, bool
            ) override { return {}; }
            nokia::JvmHostCallResult readHostStaticField(
                const std::string&, const std::string&, const std::string&
            ) override { return {}; }
            void onUnsupportedCall(const std::string&, const std::string&, const std::string&) override {}
        } host;
        host.target = &parsed;

        nokia::NokiaJvmInterpreter vm(host);
        const auto execRes = vm.invokeStatic(
            "com/test/NativeCalc",
            "add",
            "(II)I",
            { nokia::JvmValue::ofInt(19), nokia::JvmValue::ofInt(23) }
        );
        assert(execRes.ok && execRes.returnValue.kind == nokia::JvmValueKind::INT && execRes.returnValue.intVal == 42);

        // Reject corrupt huge attribute length without crashing or allocating gigabytes
        std::vector<uint8_t> badCls = cls;
        badCls[attrLenOffset] = 0x7Fu;
        badCls[attrLenOffset + 1u] = 0xFFu;
        badCls[attrLenOffset + 2u] = 0xFFu;
        badCls[attrLenOffset + 3u] = 0xFFu;
        nokia::JvmClassFile badParsed;
        assert(!nokia::NokiaJvmCore::parseClassFile(badCls.data(), badCls.size(), badParsed, parseErr));
    }

    // Nokia S40 OS Live Radio Service (Pure C++20)
    assert(nokia::NokiaOsCore::radioIsValidStreamUrl("https://stream.example.com/live.mp3", true));
    assert(!nokia::NokiaOsCore::radioIsValidStreamUrl("http://stream.example.com/live.mp3", true));
    assert(nokia::NokiaOsCore::radioIsValidStreamUrl("http://stream.example.com/live.mp3", false));
    assert(!nokia::NokiaOsCore::radioIsValidStreamUrl("javascript:alert(1)", true));
    const std::string radioApiUrl = nokia::NokiaOsCore::radioBuildApiSearchUrl(
        "https://de1.api.radio-browser.info/",
        "IN",
        "hindi news",
        20
    );
    assert(radioApiUrl.find("https://de1.api.radio-browser.info/json/stations/search?") == 0);
    assert(radioApiUrl.find("is_https=true") != std::string::npos);
    assert(radioApiUrl.find("countrycode=IN") != std::string::npos);
    assert(radioApiUrl.find("name=hindi%20news") != std::string::npos);
    assert(radioApiUrl.find("limit=20") != std::string::npos);

    core.radioSetStations({
        { "st-1", "Vividh Bharati", "India", "MP3", "https://stream.example.com/one.mp3", 128 },
        { "st-bad", "Insecure", "India", "MP3", "http://stream.example.com/insecure.mp3", 64 },
        { "st-2", "AIR FM Gold", "India", "AAC", "https://stream.example.com/two.aac", 96 }
    });
    assert(core.radioStationCount() == 2); // insecure HTTP stream filtered out
    assert(core.radioCurrentIndex() == 0);
    assert(core.radioCurrentStation().id == "st-1");
    assert(core.radioStepStation(1) == 1);
    assert(core.radioCurrentStation().id == "st-2");
    assert(core.radioStepStation(1) == 0);
    assert(core.radioStepStation(-1) == 1);
    core.radioClearStations();
    assert(core.radioStationCount() == 0);
    assert(core.radioTunerMode() == nokia::RadioTunerMode::ONLINE);
    core.radioSetTunerMode(nokia::RadioTunerMode::OFFLINE_HW);
    assert(core.radioTunerMode() == nokia::RadioTunerMode::OFFLINE_HW);
    assert(core.radioSetHwFreqKhz(87500) == 87500);
    assert(core.radioStepHwFreq(-1) == 108000);
    assert(core.radioStepHwFreq(1) == 87500);
    assert(core.radioSetHwFreqKhz(98340) == 98300);
    assert(nokia::NokiaOsCore::radioFormatFreqMhz(98300) == "98.3 MHz");
    core.radioSetTunerMode(nokia::RadioTunerMode::ONLINE);

    // Nokia S40 OS Calculator Service (Pure C++20)
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateBinary(7.0, 5.0, "+") - 12.0) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateBinary(9.0, 4.0, "-") - 5.0) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateBinary(6.0, 7.0, "\xC3\x97") - 42.0) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateBinary(20.0, 4.0, "\xC3\xB7") - 5.0) < 1e-9);
    assert(std::isnan(nokia::NokiaOsCore::calcEvaluateBinary(5.0, 0.0, "\xC3\xB7")));
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateBinary(2.0, 8.0, "^") - 256.0) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateUnary(81.0, "\xE2\x88\x9A") - 9.0) < 1e-9);
    assert(std::isnan(nokia::NokiaOsCore::calcEvaluateUnary(-1.0, "\xE2\x88\x9A")));
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateUnary(9.0, "x\xC2\xB2") - 81.0) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateUnary(4.0, "1/x") - 0.25) < 1e-9);
    assert(std::isnan(nokia::NokiaOsCore::calcEvaluateUnary(0.0, "1/x")));
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluateUnary(5.0, "+/\xE2\x88\x92") - (-5.0)) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluatePercent(200.0, true, "+", 10.0) - 20.0) < 1e-9);
    assert(std::fabs(nokia::NokiaOsCore::calcEvaluatePercent(200.0, true, "\xC3\x97", 10.0) - 0.1) < 1e-9);
    assert(nokia::NokiaOsCore::calcFormatNumber(0.1 + 0.2) == "0.3");
    assert(nokia::NokiaOsCore::calcFormatNumber(-0.0) == "0");
    assert(nokia::NokiaOsCore::calcFormatNumber(std::numeric_limits<double>::quiet_NaN()) == "Error");

    // Nokia S40 OS Theme & Wallpaper Service (Pure C++20)
    assert(nokia::NokiaThemeService::resolveThemeId("midnight_red") == "xpress_red");
    assert(nokia::NokiaThemeService::resolveThemeId("midnight_slate") == "xpress_red");
    assert(nokia::NokiaThemeService::resolveThemeId("sunset_amber") == "warm_amber");
    assert(nokia::NokiaThemeService::resolveThemeId("unknown_theme") == "nokia_blue");
    assert(nokia::NokiaThemeService::matchingWallpaperForTheme("warm_amber") == "warm_amber");
    assert(nokia::NokiaThemeService::paletteForId("xpress_red").isDark);
    assert(!nokia::NokiaThemeService::paletteForId("nokia_blue").isDark);
    assert(nokia::NokiaThemeService::isStandbyScrimLight("black"));
    assert(!nokia::NokiaThemeService::isStandbyScrimLight("white"));
    core.themeSetActive("sunset_amber");
    assert(core.themeActiveId() == "warm_amber");
    core.themeSetActiveWallpaper("warm_amber");
    assert(core.themeActiveWallpaperId() == "warm_amber");
    assert(nokia::NokiaThemeService::resolveWallpaperId("cozy_doll") == "cozy_doll");
    assert(nokia::NokiaThemeService::resolveWallpaperId("green_valley") == "green_valley");
    assert(nokia::NokiaThemeService::resolveWallpaperId("sakura_art") == "sakura_art");
    assert(nokia::NokiaThemeService::resolveWallpaperId("ocean_aurora") == "ocean_aurora");

    // Nokia S40 OS Sound Profile Service (Pure C++20)
    const auto silentProf = nokia::NokiaProfileService::defaultsFor("silent");
    assert(silentProf.ringVolume == 0 && !silentProf.vibratingAlert && silentProf.ringingType == "Silent");
    const auto vibProf = nokia::NokiaProfileService::defaultsFor("vibration");
    assert(vibProf.ringVolume == 0 && vibProf.vibratingAlert && vibProf.ringingType == "Silent" && !vibProf.warningTones);
    const auto meetingProf = nokia::NokiaProfileService::defaultsFor("meeting");
    assert(meetingProf.ringVolume == 1 && meetingProf.vibratingAlert && meetingProf.ringingType == "Beep once");
    const auto outdoorProf = nokia::NokiaProfileService::defaultsFor("outdoor");
    assert(outdoorProf.ringVolume == 5 && outdoorProf.keypadToneLevel == 3 && outdoorProf.vibratingAlert);
    const auto pagerProf = nokia::NokiaProfileService::defaultsFor("pager");
    assert(pagerProf.ringVolume == 0 && pagerProf.vibratingAlert && pagerProf.warningTones);
    const auto generalProf = nokia::NokiaProfileService::defaultsFor("general");
    assert(generalProf.ringVolume == 3 && generalProf.ringingType == "Ringing");

    // Nokia S40 OS Multi-Tap & T9 Input Service (Pure C++20)
    assert(nokia::NokiaInputService::nextMode(0) == 1);
    assert(nokia::NokiaInputService::nextMode(4) == 0);
    assert(nokia::NokiaInputService::badgeFor(0, "en") == "Abc");
    assert(nokia::NokiaInputService::badgeFor(4, "hi") == "123");
    assert(!nokia::NokiaInputService::badgeFor(0, "hi").empty());
    const auto t9Nokia = nokia::NokiaInputService::t9Candidates("66542");
    bool foundNokia = false;
    for (const auto& w : t9Nokia) {
        if (w == "nokia") foundNokia = true;
    }
    assert(foundNokia);
    assert(nokia::NokiaInputService::charForMultiTap('2', 0, 0, "en") == "A");
    assert(nokia::NokiaInputService::charForMultiTap('2', 1, 1, "en") == "b");
    assert(nokia::NokiaInputService::charForMultiTap('2', 0, 4, "en") == "2");
    assert(nokia::NokiaInputService::defaultModeForType(nokia::NokiaInputService::kTypeDate) == nokia::NokiaInputService::kModeNumeric);
    assert(nokia::NokiaInputService::defaultModeForType(nokia::NokiaInputService::kTypeNumber) == nokia::NokiaInputService::kModeNumeric);
    assert(nokia::NokiaInputService::defaultModeForType(nokia::NokiaInputService::kTypePhone) == nokia::NokiaInputService::kModeNumeric);
    assert(nokia::NokiaInputService::defaultModeForType(nokia::NokiaInputService::kTypePin) == nokia::NokiaInputService::kModeNumeric);
    assert(nokia::NokiaInputService::defaultModeForType(nokia::NokiaInputService::kTypeEmail) == nokia::NokiaInputService::kModeAbcLower);
    assert(nokia::NokiaInputService::defaultModeForType(nokia::NokiaInputService::kTypeUrl) == nokia::NokiaInputService::kModeAbcLower);
    assert(!nokia::NokiaInputService::allowsModeSwitch(nokia::NokiaInputService::kTypeDate));
    assert(!nokia::NokiaInputService::allowsModeSwitch(nokia::NokiaInputService::kTypeNumber));
    assert(nokia::NokiaInputService::allowsModeSwitch(nokia::NokiaInputService::kTypeText));
    assert(nokia::NokiaInputService::inputTypeFromHtmlType("number") == nokia::NokiaInputService::kTypeNumber);
    assert(nokia::NokiaInputService::inputTypeFromHtmlType("tel") == nokia::NokiaInputService::kTypePhone);
    assert(nokia::NokiaInputService::inputTypeFromHtmlType("password") == nokia::NokiaInputService::kTypePassword);
    assert(nokia::NokiaInputService::inputTypeFromHtmlType("date") == nokia::NokiaInputService::kTypeDate);
    assert(nokia::NokiaInputService::inputTypeFromHtmlType("email") == nokia::NokiaInputService::kTypeEmail);
    assert(nokia::NokiaInputService::formatDateDigits("30122026") == "30/12/2026");
    assert(nokia::NokiaInputService::formatDateDigits("30ab12") == "30/12");
    assert(nokia::NokiaInputService::formatTimeDigits("0935") == "09:35");

    // Nokia S40 OS Connectivity Service (Pure C++20)
    assert(nokia::NokiaConnectivityService::canEnableBluetooth(false) == nokia::ConnectivityPolicyResult::ALLOW);
    assert(nokia::NokiaConnectivityService::canEnableBluetooth(true) == nokia::ConnectivityPolicyResult::ERR_FLIGHT_MODE);
    assert(nokia::NokiaConnectivityService::canEnableWifi(true) == nokia::ConnectivityPolicyResult::ERR_FLIGHT_MODE);
    assert(nokia::NokiaConnectivityService::canEnableHotspot(false, "Nokia-112", "1234", "WPA2-PSK")
           == nokia::ConnectivityPolicyResult::ERR_INVALID_PASSWORD);
    assert(nokia::NokiaConnectivityService::canEnableHotspot(false, "Nokia-112", "12345678", "WPA2-PSK")
           == nokia::ConnectivityPolicyResult::ALLOW);
    assert(nokia::NokiaConnectivityService::canEnableHotspot(false, "Nokia-112", "", "Open")
           == nokia::ConnectivityPolicyResult::ALLOW);
    assert(nokia::NokiaConnectivityService::cycleHotspotSecurity("WPA2-PSK") == "WPA-PSK");
    assert(nokia::NokiaConnectivityService::cycleHotspotSecurity("WPA-PSK") == "Open");
    assert(nokia::NokiaConnectivityService::cycleHotspotSecurity("Open") == "WPA2-PSK");
    assert(nokia::NokiaConnectivityService::normalizeUsbMode("File transfer") == "File storage");
    nokia::NokiaConnectivityState cs{};
    cs.bluetoothOn = true;
    cs.wifiEnabled = true;
    cs.wifiConnected = true;
    cs.mobileDataEnabled = false;
    cs.flightMode = false;
    core.connSyncState(cs);
    assert(core.connStatusSummary() == "WiFi+BT");
    cs.flightMode = true;
    core.connSyncState(cs);
    assert(core.connStatusSummary() == "FLIGHT");
    assert(!core.connState().bluetoothOn && !core.connState().wifiEnabled);

    // Nokia S40 OS Music Player & Video Player Service (Pure C++20)
    assert(nokia::NokiaOsCore::mediaIsAudioFile("song.mp3", "audio/mpeg", "Music"));
    assert(!nokia::NokiaOsCore::mediaIsAudioFile("clip.mp4", "video/mp4", "Music"));
    assert(nokia::NokiaOsCore::mediaIsVideoFile("clip.mp4", "video/mp4", "Videos"));
    assert(!nokia::NokiaOsCore::mediaIsVideoFile("notes.txt", "text/plain", "Videos"));
    assert(nokia::NokiaOsCore::mediaClassifyKind("movie.mkv", "", "Others") == NOKIA_MEDIA_VIDEO);
    assert(nokia::NokiaOsCore::mediaClassifyKind("memo.amr", "", "Recordings") == NOKIA_MEDIA_AUDIO);

    // Keypad bindings: tap Left/Right skips in BOTH Music & Video; HOLD Left/Right seeks & UP/DOWN adjust volume in BOTH!
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_LEFT, false, false) == nokia::MediaKeyAction::PREV_ITEM);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_RIGHT, false, false) == nokia::MediaKeyAction::NEXT_ITEM);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_LEFT, true, false) == nokia::MediaKeyAction::SEEK_BACK);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_RIGHT, true, true) == nokia::MediaKeyAction::SEEK_FORWARD);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_UP, false, false) == nokia::MediaKeyAction::VOLUME_UP);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_DOWN, false, false) == nokia::MediaKeyAction::VOLUME_DOWN);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_UP, true, true) == nokia::MediaKeyAction::VOLUME_UP);
    assert(nokia::NokiaOsCore::mediaHandleMusicKey(NOKIA_KEY_DOWN, true, true) == nokia::MediaKeyAction::VOLUME_DOWN);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_LEFT, false, false) == nokia::MediaKeyAction::PREV_ITEM);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_RIGHT, false, false) == nokia::MediaKeyAction::NEXT_ITEM);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_LEFT, true, false) == nokia::MediaKeyAction::SEEK_BACK);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_RIGHT, true, true) == nokia::MediaKeyAction::SEEK_FORWARD);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_UP, false, false) == nokia::MediaKeyAction::VOLUME_UP);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_DOWN, false, false) == nokia::MediaKeyAction::VOLUME_DOWN);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_UP, true, true) == nokia::MediaKeyAction::VOLUME_UP);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_DOWN, true, true) == nokia::MediaKeyAction::VOLUME_DOWN);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_STAR, false, false) == nokia::MediaKeyAction::TOGGLE_MUTE);
    assert(nokia::NokiaOsCore::mediaHandleVideoKey(NOKIA_KEY_HASH, false, false) == nokia::MediaKeyAction::RESTART);
    assert(nokia::NokiaOsCore::mediaSeekDeltaForKey(true, false) == 5000ULL);
    assert(nokia::NokiaOsCore::mediaSeekDeltaForKey(true, true) == 3000ULL);

    struct VirtualMediaState {
        bool open = false;
        NokiaMediaKind kind = NOKIA_MEDIA_NONE;
        NokiaMediaState st = NOKIA_MEDIA_IDLE;
        uint64_t posMs = 0ULL;
        uint64_t durMs = 60000ULL;
        uint8_t vol = 80;
        bool muted = false;
    } vmedia;
    NokiaHalDevice mediaHal = makeVirtualHal(vdisp);
    mediaHal.user_ctx = &vmedia;
    mediaHal.timer.monotonic_ms = vtimerMonotonic;
    mediaHal.media.open = [](void* ctx, const char* p, NokiaMediaKind k) -> bool {
        if (!p || !p[0]) return false;
        auto* m = static_cast<VirtualMediaState*>(ctx);
        m->open = true; m->kind = k; m->st = NOKIA_MEDIA_STOPPED; m->posMs = 0ULL;
        return true;
    };
    mediaHal.media.play = [](void* ctx) -> bool {
        auto* m = static_cast<VirtualMediaState*>(ctx);
        if (!m->open) return false;
        m->st = NOKIA_MEDIA_PLAYING; return true;
    };
    mediaHal.media.pause = [](void* ctx) -> bool {
        auto* m = static_cast<VirtualMediaState*>(ctx);
        if (m->st != NOKIA_MEDIA_PLAYING) return false;
        m->st = NOKIA_MEDIA_PAUSED; return true;
    };
    mediaHal.media.stop = [](void* ctx) {
        auto* m = static_cast<VirtualMediaState*>(ctx);
        m->st = NOKIA_MEDIA_STOPPED; m->posMs = 0ULL;
    };
    mediaHal.media.seek_ms = [](void* ctx, uint64_t pos) -> bool {
        auto* m = static_cast<VirtualMediaState*>(ctx);
        m->posMs = pos; return true;
    };
    mediaHal.media.set_volume = [](void* ctx, uint8_t v) { static_cast<VirtualMediaState*>(ctx)->vol = v; };
    mediaHal.media.set_muted = [](void* ctx, bool mu) { static_cast<VirtualMediaState*>(ctx)->muted = mu; };
    mediaHal.media.get_duration_ms = [](void* ctx) -> uint64_t { return static_cast<VirtualMediaState*>(ctx)->durMs; };
    mediaHal.media.get_position_ms = [](void* ctx) -> uint64_t { return static_cast<VirtualMediaState*>(ctx)->posMs; };

    nokia::NokiaOsCore mediaCore(mediaHal);
    mediaCore.initialize(480, 640, 240);
    mediaCore.musicSetPlaylist({
        {101, "Track 1.mp3", "/tmp/t1.mp3", "audio/mpeg", 1024, NOKIA_MEDIA_AUDIO},
        {102, "Track 2.mp3", "/tmp/t2.mp3", "audio/mpeg", 2048, NOKIA_MEDIA_AUDIO},
        {103, "Track 3.mp3", "/tmp/t3.mp3", "audio/mpeg", 512, NOKIA_MEDIA_AUDIO}
    });
    assert(mediaCore.musicOpen(101, "/tmp/t1.mp3", "Track 1.mp3", 0));
    assert(mediaCore.musicPlay());
    assert(mediaCore.musicState().playState == NOKIA_MEDIA_PLAYING);
    mediaCore.musicSyncState(NOKIA_MEDIA_PLAYING, 10000ULL, 60000ULL);
    assert(mediaCore.musicSeekBy(5000) == 15000ULL);
    assert(mediaCore.musicSeekBy(3000) == 18000ULL); // rapid hold-seek accumulation
    assert(mediaCore.musicSeekBy(999999) == 60000ULL);
    assert(mediaCore.musicSeekBy(-999999) == 0ULL);
    assert(mediaCore.musicAdjustVolume(30) == 100);
    assert(mediaCore.musicAdjustVolume(-200) == 0);
    assert(mediaCore.musicNextIndexOnComplete(7) == 1);
    assert(mediaCore.musicNextIndexOnComplete(7) == 2);
    assert(mediaCore.musicNextIndexOnComplete(7) == -1);
    assert(mediaCore.musicToggleRepeat());
    assert(mediaCore.musicNextIndexOnComplete(7) == 0);
    assert(mediaCore.musicCycleRepeatMode() == 2); // Repeat One
    assert(mediaCore.musicNextIndexOnComplete(7) == 0);
    assert(mediaCore.musicCycleRepeatMode() == 0); // Repeat Off
    assert(mediaCore.musicToggleShuffle());
    assert(mediaCore.musicNextIndexOnComplete(13) != 0);

    mediaCore.videoSetPlaylist({
        {201, "Demo.mp4", "/tmp/demo.mp4", "video/mp4", 4096, NOKIA_MEDIA_VIDEO}
    });
    assert(mediaCore.videoOpen(201, "/tmp/demo.mp4", "Demo.mp4", 0));
    assert(mediaCore.videoPlay());
    mediaCore.videoSyncState(NOKIA_MEDIA_PLAYING, 5000ULL, 30000ULL);
    assert(mediaCore.videoSeekBy(5000) == 10000ULL);
    assert(mediaCore.videoSeekBy(3000) == 13000ULL);
    assert(mediaCore.videoToggleMute() && vmedia.muted);
    assert(mediaCore.videoAdjustVolume(10) == 95 && !mediaCore.videoState().muted && !vmedia.muted);
    mediaCore.videoStop();
    assert(mediaCore.videoState().playState == NOKIA_MEDIA_STOPPED);

    // Nokia S40 OS Settings Service (Language, 12h/24h, APN, Dual SIM)
    assert(nokia::NokiaOsCore::settingsNormalizeLanguageCode("HI") == "hi");
    assert(nokia::NokiaOsCore::settingsNormalizeLanguageCode("xx") == "en");
    assert(nokia::NokiaOsCore::settingsLanguageLabel("es") == "Español");
    assert(nokia::NokiaOsCore::settingsFormatTimeHm(0, 5, true) == "00:05");
    assert(nokia::NokiaOsCore::settingsFormatTimeHm(0, 5, false) == "12:05 AM");
    assert(nokia::NokiaOsCore::settingsFormatTimeHm(12, 0, false) == "12:00 PM");
    assert(nokia::NokiaOsCore::settingsFormatTimeHm(13, 7, false) == "1:07 PM");
    assert(nokia::NokiaOsCore::settingsIsValidApn("internet"));
    assert(nokia::NokiaOsCore::settingsIsValidApn("jionet.apn-1"));
    assert(!nokia::NokiaOsCore::settingsIsValidApn(""));
    assert(!nokia::NokiaOsCore::settingsIsValidApn(".bad"));
    assert(!nokia::NokiaOsCore::settingsIsValidApn("bad apn"));
    assert(nokia::NokiaOsCore::settingsIsValidProxyPort(8080));
    assert(!nokia::NokiaOsCore::settingsIsValidProxyPort(70000));
    assert(nokia::NokiaOsCore::settingsResolveSimSlot(
        nokia::SimActionKind::CALL, "Dual SIM", "Ask always", true, true) == nokia::SimSlotResolution::ASK);
    assert(nokia::NokiaOsCore::settingsResolveSimSlot(
        nokia::SimActionKind::CALL, "Dual SIM", "SIM 2", true, true) == nokia::SimSlotResolution::SIM_2);
    assert(nokia::NokiaOsCore::settingsResolveSimSlot(
        nokia::SimActionKind::CALL, "SIM 1 only", "SIM 2", true, true) == nokia::SimSlotResolution::SIM_1);
    assert(nokia::NokiaOsCore::settingsResolveSimSlot(
        nokia::SimActionKind::SMS, "SIM 2 only", "Ask always", true, false) == nokia::SimSlotResolution::NONE);
    assert(nokia::NokiaOsCore::settingsResolveSimSlot(
        nokia::SimActionKind::DATA, "Dual SIM", "Ask always", true, true) == nokia::SimSlotResolution::SIM_1);
    nokia::NokiaSettingsState st{};
    st.languageCode = "hi";
    st.time24h = false;
    st.dualSimMode = "Dual SIM";
    st.configApn = "airtelgprs.com";
    core.settingsSyncState(st);
    assert(core.settingsStatusSummary() == "hi/12h/DS/apn:airtelgprs.com");

    // Nokia S40 2-tab [Emoji][Symbol] grid picker state machine
    assert(nokia::NokiaOsCore::inputEmojiPalette().size() == 30);
    assert(nokia::NokiaOsCore::inputSymbolPalette().size() == 30);
    auto sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(0, true, 0, NOKIA_KEY_RIGHT);
    assert(sp.activeTab == 1 && sp.inTabBar && sp.selectedIndex == 0);
    sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(sp.activeTab, sp.inTabBar, sp.selectedIndex, NOKIA_KEY_DOWN);
    assert(sp.activeTab == 1 && !sp.inTabBar && sp.selectedIndex == 0);
    sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(sp.activeTab, sp.inTabBar, sp.selectedIndex, NOKIA_KEY_RIGHT);
    assert(!sp.inTabBar && sp.selectedIndex == 1);
    sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(sp.activeTab, sp.inTabBar, sp.selectedIndex, NOKIA_KEY_DOWN);
    assert(!sp.inTabBar && sp.selectedIndex == 6);
    sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(sp.activeTab, sp.inTabBar, sp.selectedIndex, NOKIA_KEY_UP);
    assert(!sp.inTabBar && sp.selectedIndex == 1);
    sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(sp.activeTab, sp.inTabBar, sp.selectedIndex, NOKIA_KEY_UP);
    assert(sp.inTabBar && sp.selectedIndex == 0);
    sp = nokia::NokiaOsCore::inputSymbolPickerHandleKey(sp.activeTab, sp.inTabBar, sp.selectedIndex, NOKIA_KEY_STAR);
    assert(sp.action == nokia::NokiaInputService::SymbolPickerAction::CLOSE);

    // Nokia S40 OS Emergency Alerts (WEA / Cell Broadcast, Pure C++20)
    assert(!nokia::NokiaOsCore::alertCanDisableCategory(0));
    assert(nokia::NokiaOsCore::alertCanDisableCategory(4));
    assert(nokia::NokiaOsCore::alertChannelForCategory(0) == 4370);
    assert(nokia::NokiaOsCore::alertChannelForCategory(4) == 4380);
    assert(core.alertIsCategoryEnabled(0));
    assert(!core.alertSetCategoryEnabled(0, false)); // National mandatory cannot be turned off
    assert(core.alertIsCategoryEnabled(0));
    assert(!core.alertIsCategoryEnabled(4)); // Test alerts default OFF
    assert(!core.alertDispatch(4, "Test", "Should be blocked", 1000LL));
    assert(!core.alertHasActive());
    assert(core.alertSetCategoryEnabled(4, true));
    assert(core.alertDispatch(4, "परीक्षण चेतावनी ⚠️", "यह Nokia OS परीक्षण अलर्ट है।", 2000LL));
    assert(core.alertHasActive());
    assert(core.alertActive().title == "परीक्षण चेतावनी ⚠️");
    assert(core.alertActive().channelId == 4380);
    core.alertDismissActive();
    assert(!core.alertHasActive());
    assert(core.alertHistory().size() == 1);
    assert(core.alertHistory()[0].acknowledged);
    assert(core.alertDispatch(0, "National Alert", "Severe weather warning", 3000LL));
    assert(core.alertHasActive() && core.alertHistory().size() == 2);
    core.alertDismissActive();
    core.alertClearHistory();
    assert(core.alertHistory().empty());

    // Nokia S40 C++20 Pixel Framebuffer: Screen Off, Always-on display (Digital/Analogue), and Standby
    {
        constexpr int32_t kW = 480;
        constexpr int32_t kH = 600;
        std::vector<uint32_t> fb(static_cast<size_t>(kW * kH), 0xFFFFFFFFu);

        // 1. Always-on display OFF -> pure black 480x600 screen (no status/softkey bars)
        nokia::NokiaFbRenderState fbOff{};
        fbOff.mode = 6;
        fbOff.heroDarkSurface = false;
        fbOff.heroStatus = "OFF";
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbOff));
        for (uint32_t px : fb) {
            assert(px == 0xFF000000u);
        }

        // 2. Always-on display ON (Digital clock with AM/PM inline) -> black top/bottom edges, lit center clock
        nokia::NokiaFbRenderState fbAodDigital{};
        fbAodDigital.mode = 6;
        fbAodDigital.heroDarkSurface = true;
        fbAodDigital.heroStatus = "DIGITAL";
        fbAodDigital.heroValue = "7:45 PM";
        fbAodDigital.heroSub = "30.12.2026";
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbAodDigital));
        assert(fb[static_cast<size_t>(10 * kW + 10)] == 0xFF000000u);
        assert(fb[static_cast<size_t>((kH - 10) * kW + 10)] == 0xFF000000u);
        bool hasClockLit = false;
        for (int32_t y = 180; y < 320 && !hasClockLit; ++y) {
            for (int32_t x = 80; x < 400; ++x) {
                if (fb[static_cast<size_t>(y * kW + x)] != 0xFF000000u) {
                    hasClockLit = true;
                    break;
                }
            }
        }
        assert(hasClockLit);

        // 3. Always-on display ON (Analogue clock) -> lit pixels in dial ring & hands
        nokia::NokiaFbRenderState fbAodAnalogue{};
        fbAodAnalogue.mode = 6;
        fbAodAnalogue.heroDarkSurface = true;
        fbAodAnalogue.heroStatus = "ANALOGUE";
        fbAodAnalogue.heroSub = "30.12.2026";
        fbAodAnalogue.calSelectedDay = 15;
        fbAodAnalogue.calTodayDay = 45;
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbAodAnalogue));
        bool hasDialLit = false;
        for (int32_t y = 110; y < 370 && !hasDialLit; ++y) {
            for (int32_t x = 110; x < 370; ++x) {
                if (fb[static_cast<size_t>(y * kW + x)] != 0xFF000000u) {
                    hasDialLit = true;
                    break;
                }
            }
        }
        assert(hasDialLit);

        // 4. Standby Home Screen renders cleanly at 480x600 with 12h AM/PM inline clock
        core.uiResetToStandby();
        nokia::NokiaFbRenderState fbStandby{};
        fbStandby.mode = 0;
        fbStandby.clockText = "7:45 PM";
        fbStandby.dateText = "30.12.2026";
        fbStandby.operatorName = "NOKIA";
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbStandby));

        // 5. Frameless Keyguard Lock Screen matches Standby vertical stack (clock -> date -> SIM/operator)
        nokia::NokiaFbRenderState fbLock{};
        fbLock.mode = 3;
        fbLock.heroDarkSurface = true;
        fbLock.heroValue = "7:45 PM";
        fbLock.heroSub = "30.12.2026";
        fbLock.operatorName = "NOKIA";
        fbLock.softLeft = "Unlock";
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbLock));

        // 6. Mode 7 J2ME & HAL Live Canvas compositing inside pure C++20 framebuffer
        std::vector<uint32_t> j2meSrc(128u * 160u, 0xFF0000FFu); // Pure red RGBA_8888 (R=FF, G=00, B=00, A=FF)
        nokia::NokiaFbRenderState fbGame{};
        fbGame.mode = 7;
        fbGame.j2mePixels = j2meSrc.data();
        fbGame.j2meStridePx = 128;
        fbGame.j2meWidth = 128;
        fbGame.j2meHeight = 160;
        fbGame.j2meScaleMode = 1; // ASPECT_FIT
        fbGame.j2meTargetW = 128;
        fbGame.j2meTargetH = 160;
        fbGame.softLeft = "Options";
        fbGame.softRight = "Back";
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbGame));
        // Center pixel of game viewport (x=240, y=300) must match blitted game pixel
        assert(fb[static_cast<size_t>(300 * kW + 240)] == 0xFF0000FFu);

        // 6b. Clean blank 12-digit Dialer without header bar, card border, or instructions
        nokia::NokiaFbRenderState fbDialer{};
        fbDialer.mode = 3;
        fbDialer.headerTitle = "";
        fbDialer.heroStatus = "DIALER";
        fbDialer.heroValue = "987654321012";
        fbDialer.screenBgArgb = 0xFFF6F9FEu;
        fbDialer.textPrimaryArgb = 0xFF0D1D34u;
        fbDialer.accentArgb = 0xFF1472D4u;
        fbDialer.softLeft = "Options";
        fbDialer.softCenter = "Call";
        fbDialer.softRight = "Clear";
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbDialer));
        const uint32_t expectedDialBg = nokia::NokiaFramebufferRenderer::argbToRgba(0xFFF6F9FEu);
        // Area immediately below status bar (y=60) must be pure theme canvas background (no Dial header bar or card top border)
        assert(fb[static_cast<size_t>(60 * kW + 240)] == expectedDialBg);
        assert(fb[static_cast<size_t>(120 * kW + 24)] == expectedDialBg);

        // 6c. Theme-adaptive Calling screen adapts gradient to theme headerArgb/accentArgb & renders DTMF inline
        nokia::NokiaFbRenderState fbCallRed{};
        fbCallRed.mode = 3;
        fbCallRed.heroDarkSurface = true;
        fbCallRed.heroStatus = "CONNECTED";
        fbCallRed.heroValue = "Helpline";
        fbCallRed.heroSub = "198";
        fbCallRed.headerArgb = 0xFF7D1121u;
        fbCallRed.accentArgb = 0xFFE63946u;
        fbCallRed.rowLabels = {"Time", "DTMF", "SIM"};
        fbCallRed.rowValues = {"00:12", "14*#890123", "SIM 1"};
        assert(core.uiRenderFramebuffer(fb.data(), kW, kW, kH, fbCallRed));
        const uint32_t edgeCallPx = fb[static_cast<size_t>(70 * kW + 10)];
        const uint8_t redCh = static_cast<uint8_t>(edgeCallPx & 0xFFu);
        const uint8_t blueCh = static_cast<uint8_t>((edgeCallPx >> 16) & 0xFFu);
        assert(redCh > blueCh);
    }

    // 7. Pure C++20 OpenGL ES 3.0 GPU Engine & direct GLES30 JVM binding (zero silent fallback)
    {
        nokia::NokiaGpuEngine gpu;
        assert(!gpu.hasContext());
        if (!gpu.isHardwareAvailable()) {
            assert(!gpu.initContext(240, 320));
            assert(gpu.lastError().find("GPU ERROR:") == 0);
            nokia::JvmExecResult glRes;
            assert(nokia::tryInvokeGles30Method(gpu, nokia::kNokiaGles30Class, "glClear", "(I)V", {nokia::JvmValue::ofInt(NOKIA_GPU_COLOR_BUFFER_BIT)}, glRes));
            assert(!glRes.ok && glRes.thrownObject != nullptr);
            assert(glRes.errorMessage.find("GPU ERROR:") == 0);
        }
        nokia::JvmValue cVal;
        assert(nokia::tryReadGles30StaticField(nokia::kNokiaGles30Class, "GL_TRIANGLES", cVal));
        assert(cVal.asInt() == NOKIA_GPU_TRIANGLES);
        assert(nokia::tryReadGles30StaticField(nokia::kNokiaGles30Class, "GL_VERTEX_SHADER", cVal));
        assert(cVal.asInt() == NOKIA_GPU_SHADER_VERTEX);
        assert(!nokia::tryReadGles30StaticField("other/Class", "GL_TRIANGLES", cVal));
    }

    // 8. Pure C++20 Multi-Script Font Engine & Shaper (22 Indian Languages + RTL)
    {
        using nokia::NokiaFontEngine;
        using nokia::NokiaFontScript;

        // UTF-8 decoding + script detection across Indic, Ol Chiki, Arabic & Latin
        size_t pos = 0;
        assert(NokiaFontEngine::decodeUtf8("₹", pos) == 0x20B9u && pos == 3);
        assert(NokiaFontEngine::scriptForCodepoint(0x0939u) == NokiaFontScript::DEVANAGARI);
        assert(NokiaFontEngine::scriptForCodepoint(0x0985u) == NokiaFontScript::BENGALI);
        assert(NokiaFontEngine::scriptForCodepoint(0x0A05u) == NokiaFontScript::GURMUKHI);
        assert(NokiaFontEngine::scriptForCodepoint(0x0A85u) == NokiaFontScript::GUJARATI);
        assert(NokiaFontEngine::scriptForCodepoint(0x0B05u) == NokiaFontScript::ORIYA);
        assert(NokiaFontEngine::scriptForCodepoint(0x0B85u) == NokiaFontScript::TAMIL);
        assert(NokiaFontEngine::scriptForCodepoint(0x0C05u) == NokiaFontScript::TELUGU);
        assert(NokiaFontEngine::scriptForCodepoint(0x0C85u) == NokiaFontScript::KANNADA);
        assert(NokiaFontEngine::scriptForCodepoint(0x0D05u) == NokiaFontScript::MALAYALAM);
        assert(NokiaFontEngine::scriptForCodepoint(0x1C5Au) == NokiaFontScript::OL_CHIKI);
        assert(NokiaFontEngine::scriptForCodepoint(0x0627u) == NokiaFontScript::ARABIC);
        assert(NokiaFontEngine::isRtlCodepoint(0x0627u));
        assert(!NokiaFontEngine::isRtlCodepoint(0x0939u));

        // Devanagari pre-base vowel reordering: "हि" (0939 093F) -> visual (093F 0939)
        const std::vector<uint32_t> hiLogical = {0x0939u, 0x093Fu, 0x0928u, 0x094Du, 0x0926u, 0x0940u};
        const auto hiVisual = NokiaFontEngine::reorderIndicPreBase(hiLogical);
        assert(hiVisual.size() == hiLogical.size());
        assert(hiVisual[0] == 0x093Fu && hiVisual[1] == 0x0939u);

        // Urdu contextual joining: "اردو" (0627 0631 062F 0648) maps to presentation forms without dropping glyphs
        const std::vector<uint32_t> urLogical = {0x0627u, 0x0631u, 0x062Fu, 0x0648u};
        const auto urJoined = NokiaFontEngine::applyArabicJoining(urLogical);
        assert(urJoined.size() == 4u);
        assert(urJoined[0] != 0u && urJoined[3] != 0u);

        // Regression: Urdu yeh barree (06D2) is right-joining only — letter after it must NOT take final/medial form
        const std::vector<uint32_t> urBarree = {0x0644u, 0x06D2u, 0x0628u}; // ل + ے + ب
        const auto barreeJoined = NokiaFontEngine::applyArabicJoining(urBarree);
        assert(barreeJoined[0] == 0xFEDFu); // lam initial
        assert(barreeJoined[1] == 0xFBAFu); // yeh barree final
        assert(barreeJoined[2] == 0xFE8Fu); // beh isolated (NOT joined to ے)

        // Regression: heh doachashmee (06BE) joins properly (ب + ھ + ا)
        const std::vector<uint32_t> urHeh = {0x0628u, 0x06BEu, 0x0627u};
        const auto hehJoined = NokiaFontEngine::applyArabicJoining(urHeh);
        assert(hehJoined[0] == 0xFE91u && hehJoined[1] == 0xFBADu && hehJoined[2] == 0xFE8Eu);

        // Regression: Urdu/Kashmiri heh goal (06C1) and Sindhi Presentation Forms (067A, 067B, 0683)
        const std::vector<uint32_t> ksGoal = {0x0628u, 0x06C1u, 0x0627u}; // ب + ہ + ا
        const auto goalJoined = NokiaFontEngine::applyArabicJoining(ksGoal);
        assert(goalJoined[0] == 0xFE91u && goalJoined[1] == 0xFBA9u && goalJoined[2] == 0xFE8Eu);

        const std::vector<uint32_t> sdForms = {0x067Bu, 0x067Au, 0x0683u}; // ٻ + ٺ + ڃ
        const auto sdJoined = NokiaFontEngine::applyArabicJoining(sdForms);
        assert(sdJoined[0] == 0xFB54u && sdJoined[1] == 0xFB61u && sdJoined[2] == 0xFB77u);

        // Regression: Sindhi GSUB-only dual/right-join neighbors (ڪ 06AA dual-join, ڊ 068A right-join)
        const std::vector<uint32_t> sdKaf = {0x0628u, 0x06AAu, 0x0628u}; // ب + ڪ + ب
        const auto kafJoined = NokiaFontEngine::applyArabicJoining(sdKaf);
        assert(kafJoined[0] == 0xFE91u && kafJoined[1] == 0x06AAu && kafJoined[2] == 0xFE90u);

        const std::vector<uint32_t> sdDal = {0x0628u, 0x068Au, 0x0628u}; // ب + ڊ + ب
        const auto dalJoined = NokiaFontEngine::applyArabicJoining(sdDal);
        assert(dalJoined[0] == 0xFE91u && dalJoined[1] == 0x068Au && dalJoined[2] == 0xFE8Fu);

        // OpenGL ES version probe returns non-empty live string or explicit "Unavailable"
        assert(!core.gpuOpenGlVersion().empty());

        // BiDi: LTR paragraph with embedded RTL keeps LTR base direction and reverses only RTL word
        auto& fontEng = NokiaFontEngine::instance();
        const auto mixedShaped = fontEng.shapeText("Name: \xD8\xA7\xD8\xB1\xD8\xAF\xD9\x88", 16, false);
        assert(mixedShaped.size() == 10u);
        assert(mixedShaped[0].codepoint == 'N' && mixedShaped[4].codepoint == ':');
        assert(mixedShaped[6].codepoint != 0x0627u); // reversed Arabic word

        // BiDi: bracket mirroring covers (), {}, <>, «» in RTL paragraphs
        const auto mirrored = fontEng.shapeText("(\xD8\xA7) {\xD8\xA7} <\xD8\xA7> \xC2\xAB\xD8\xA7\xC2\xBB", 16, true);
        assert(!mirrored.empty());
        assert(mirrored[0].codepoint == 0x00ABu); // mirrored from »

        // OpenType GPOS: SinglePos (1), PairPos kern (2), MarkToBase (4), MarkToMark (6), plus truncated safety
        auto pushU16 = [](std::vector<uint8_t>& b, uint16_t v) {
            b.push_back(static_cast<uint8_t>((v >> 8u) & 0xFFu));
            b.push_back(static_cast<uint8_t>(v & 0xFFu));
        };
        auto pushS16 = [&](std::vector<uint8_t>& b, int16_t v) { pushU16(b, static_cast<uint16_t>(v)); };
        auto pushU32 = [](std::vector<uint8_t>& b, uint32_t v) {
            b.push_back(static_cast<uint8_t>((v >> 24u) & 0xFFu));
            b.push_back(static_cast<uint8_t>((v >> 16u) & 0xFFu));
            b.push_back(static_cast<uint8_t>((v >> 8u) & 0xFFu));
            b.push_back(static_cast<uint8_t>(v & 0xFFu));
        };
        auto patchU16 = [](std::vector<uint8_t>& b, size_t off, uint16_t v) {
            b[off] = static_cast<uint8_t>((v >> 8u) & 0xFFu);
            b[off + 1u] = static_cast<uint8_t>(v & 0xFFu);
        };
        auto makeCov1 = [&](std::vector<uint8_t>& b, std::initializer_list<uint16_t> gs) {
            const size_t start = b.size();
            pushU16(b, 1u);
            pushU16(b, static_cast<uint16_t>(gs.size()));
            for (uint16_t g : gs) pushU16(b, g);
            return start;
        };
        auto makeAnchor = [&](std::vector<uint8_t>& b, int16_t x, int16_t y) {
            const size_t start = b.size();
            pushU16(b, 1u);
            pushS16(b, x);
            pushS16(b, y);
            return start;
        };

        std::vector<uint8_t> gpos;
        pushU16(gpos, 1u); pushU16(gpos, 0u); // major, minor
        pushU16(gpos, 0u); // scriptListOff
        const size_t flPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t llPtr = gpos.size(); pushU16(gpos, 0u);

        // FeatureList: kern->lookup 0, mark->lookup 1, mkmk->lookup 2
        const size_t flOff = gpos.size(); patchU16(gpos, flPtr, static_cast<uint16_t>(flOff));
        pushU16(gpos, 3u);
        auto pushTag = [&](std::vector<uint8_t>& b, const char* t) { for (int k = 0; k < 4; ++k) b.push_back(static_cast<uint8_t>(t[k])); };
        pushTag(gpos, "kern"); const size_t f0Ptr = gpos.size(); pushU16(gpos, 0u);
        pushTag(gpos, "mark"); const size_t f1Ptr = gpos.size(); pushU16(gpos, 0u);
        pushTag(gpos, "mkmk"); const size_t f2Ptr = gpos.size(); pushU16(gpos, 0u);
        auto writeFeat = [&](size_t ptr, uint16_t lookupIdx) {
            const size_t fo = gpos.size(); patchU16(gpos, ptr, static_cast<uint16_t>(fo - flOff));
            pushU16(gpos, 0u); pushU16(gpos, 1u); pushU16(gpos, lookupIdx);
        };
        writeFeat(f0Ptr, 0u); writeFeat(f1Ptr, 1u); writeFeat(f2Ptr, 2u);

        // LookupList
        const size_t llOff = gpos.size(); patchU16(gpos, llPtr, static_cast<uint16_t>(llOff));
        pushU16(gpos, 3u);
        const size_t l0Ptr = gpos.size(); pushU16(gpos, 0u);
        const size_t l1Ptr = gpos.size(); pushU16(gpos, 0u);
        const size_t l2Ptr = gpos.size(); pushU16(gpos, 0u);

        // Lookup 0: PairPos fmt1 (glyph 10 + glyph 11 -> xAdv1 = -40)
        const size_t l0Off = gpos.size(); patchU16(gpos, l0Ptr, static_cast<uint16_t>(l0Off - llOff));
        pushU16(gpos, 2u); pushU16(gpos, 0x0008u); pushU16(gpos, 1u); // IGNORE_MARKS
        const size_t l0sPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t l0sOff = gpos.size(); patchU16(gpos, l0sPtr, static_cast<uint16_t>(l0sOff - l0Off));
        pushU16(gpos, 1u);
        const size_t l0cPtr = gpos.size(); pushU16(gpos, 0u);
        pushU16(gpos, 0x0004u); pushU16(gpos, 0u); pushU16(gpos, 1u);
        const size_t psPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t l0cOff = makeCov1(gpos, {10u}); patchU16(gpos, l0cPtr, static_cast<uint16_t>(l0cOff - l0sOff));
        const size_t psOff = gpos.size(); patchU16(gpos, psPtr, static_cast<uint16_t>(psOff - l0sOff));
        pushU16(gpos, 1u); pushU16(gpos, 11u); pushS16(gpos, -40);

        // Lookup 1: MarkToBase (mark 20 attaches to base 10: baseAnchor(250, 500), markAnchor(50, 400))
        const size_t l1Off = gpos.size(); patchU16(gpos, l1Ptr, static_cast<uint16_t>(l1Off - llOff));
        pushU16(gpos, 4u); pushU16(gpos, 0u); pushU16(gpos, 1u);
        const size_t l1sPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t l1sOff = gpos.size(); patchU16(gpos, l1sPtr, static_cast<uint16_t>(l1sOff - l1Off));
        pushU16(gpos, 1u);
        const size_t mcPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t bcPtr = gpos.size(); pushU16(gpos, 0u);
        pushU16(gpos, 1u);
        const size_t maPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t baPtr = gpos.size(); pushU16(gpos, 0u);
        patchU16(gpos, mcPtr, static_cast<uint16_t>(makeCov1(gpos, {20u}) - l1sOff));
        patchU16(gpos, bcPtr, static_cast<uint16_t>(makeCov1(gpos, {10u}) - l1sOff));
        const size_t maOff = gpos.size(); patchU16(gpos, maPtr, static_cast<uint16_t>(maOff - l1sOff));
        pushU16(gpos, 1u); pushU16(gpos, 0u); const size_t mAncPtr = gpos.size(); pushU16(gpos, 0u);
        patchU16(gpos, mAncPtr, static_cast<uint16_t>(makeAnchor(gpos, 50, 400) - maOff));
        const size_t baOff = gpos.size(); patchU16(gpos, baPtr, static_cast<uint16_t>(baOff - l1sOff));
        pushU16(gpos, 1u); const size_t bAncPtr = gpos.size(); pushU16(gpos, 0u);
        patchU16(gpos, bAncPtr, static_cast<uint16_t>(makeAnchor(gpos, 250, 500) - baOff));

        // Lookup 2: MarkToMark (mark 21 stacks above mark 20: m2Anchor(50, 520), m1Anchor(50, 420))
        const size_t l2Off = gpos.size(); patchU16(gpos, l2Ptr, static_cast<uint16_t>(l2Off - llOff));
        pushU16(gpos, 6u); pushU16(gpos, 0u); pushU16(gpos, 1u);
        const size_t l2sPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t l2sOff = gpos.size(); patchU16(gpos, l2sPtr, static_cast<uint16_t>(l2sOff - l2Off));
        pushU16(gpos, 1u);
        const size_t m1cPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t m2cPtr = gpos.size(); pushU16(gpos, 0u);
        pushU16(gpos, 1u);
        const size_t m1aPtr = gpos.size(); pushU16(gpos, 0u);
        const size_t m2aPtr = gpos.size(); pushU16(gpos, 0u);
        patchU16(gpos, m1cPtr, static_cast<uint16_t>(makeCov1(gpos, {21u}) - l2sOff));
        patchU16(gpos, m2cPtr, static_cast<uint16_t>(makeCov1(gpos, {20u}) - l2sOff));
        const size_t m1aOff = gpos.size(); patchU16(gpos, m1aPtr, static_cast<uint16_t>(m1aOff - l2sOff));
        pushU16(gpos, 1u); pushU16(gpos, 0u); const size_t m1AncPtr = gpos.size(); pushU16(gpos, 0u);
        patchU16(gpos, m1AncPtr, static_cast<uint16_t>(makeAnchor(gpos, 50, 420) - m1aOff));
        const size_t m2aOff = gpos.size(); patchU16(gpos, m2aPtr, static_cast<uint16_t>(m2aOff - l2sOff));
        pushU16(gpos, 1u); const size_t m2AncPtr = gpos.size(); pushU16(gpos, 0u);
        patchU16(gpos, m2AncPtr, static_cast<uint16_t>(makeAnchor(gpos, 50, 520) - m2aOff));

        // Wrap in minimal SFNT container
        std::vector<uint8_t> sfnt;
        pushU32(sfnt, 0x00010000u);
        pushU16(sfnt, 1u); pushU16(sfnt, 16u); pushU16(sfnt, 0u); pushU16(sfnt, 0u);
        pushTag(sfnt, "GPOS"); pushU32(sfnt, 0u); pushU32(sfnt, 28u); pushU32(sfnt, static_cast<uint32_t>(gpos.size()));
        sfnt.insert(sfnt.end(), gpos.begin(), gpos.end());

        nokia::NokiaGposTable gposTbl;
        assert(gposTbl.parseFromFont(sfnt.data(), sfnt.size()));
        assert(gposTbl.lookupCount() == 3u);
        std::vector<nokia::GposOffset> offs;
        gposTbl.apply({10u, 20u, 21u, 11u}, {500.0f, 0.0f, 0.0f, 400.0f}, {0u, 1u, 1u, 0u}, false, offs);
        assert(offs.size() == 4u);
        assert(std::fabs(offs[0].xAdvance - (-40.0f)) < 0.01f); // PairPos kern ignores marks between 10 and 11
        assert(std::fabs(offs[1].yPlacement - 100.0f) < 0.01f);  // MarkToBase: 500 - 400 = +100
        assert(std::fabs(offs[1].xPlacement - (-260.0f)) < 0.01f); // (0+250-50) - (500-40) = -260
        assert(std::fabs(offs[2].yPlacement - 200.0f) < 0.01f);  // MarkToMark chained: 100 + (520 - 420) = +200

        // RTL visual order: reversed {11, 10} matches logical PairPos (10, 11) -> xAdvance applied to glyph 10 at index 1
        std::vector<nokia::GposOffset> rtlOffs;
        gposTbl.apply({11u, 10u}, {400.0f, 500.0f}, {0u, 0u}, true, rtlOffs);
        assert(std::fabs(rtlOffs[1].xAdvance - (-40.0f)) < 0.01f);

        // Truncated GPOS table must fail safely without crashing
        nokia::NokiaGposTable badGpos;
        assert(!badGpos.parseFromFont(sfnt.data(), 40u));
    }

    // 9. Pure C++20 26-language UI string table & 26-language multi-tap keypad layouts
    {
        assert(nokia::nokiaLocaleCount() == 26u);
        const char* const kAllLangCodes[26] = {
            "en", "es", "fr", "de",
            "as", "bn", "brx", "doi", "gu", "hi", "kn", "ks", "kok",
            "mai", "ml", "mni", "mr", "ne", "or", "pa", "sa", "sat",
            "sd", "ta", "te", "ur"
        };
        for (const char* code : kAllLangCodes) {
            const auto& ls = nokia::NokiaOsCore::localeStringsFor(code);
            assert(ls.code != nullptr && std::string_view(ls.code) == code);
            const char* const fields[24] = {
                ls.menu, ls.goTo, ls.names, ls.options, ls.back, ls.select,
                ls.ok, ls.cancel, ls.exit, ls.clear, ls.messaging, ls.contacts,
                ls.callRegister, ls.settings, ls.gallery, ls.files, ls.media, ls.camera,
                ls.organiser, ls.games, ls.applications, ls.web, ls.unlock, ls.keypadLocked
            };
            for (const char* f : fields) {
                assert(f != nullptr && f[0] != '\0');
            }
        }
        // Unknown locale code falls back safely to English
        assert(std::string_view(nokia::NokiaOsCore::localeStringsFor("zz").code) == "en");

        // Multi-tap keypad layouts and native script badges for all 14 newly added languages
        const char* const kNewMultiTapCodes[14] = {
            "as", "bn", "mni", "pa", "gu", "or", "ta", "te", "kn", "ml", "sat", "ur", "ks", "sd"
        };
        for (const char* code : kNewMultiTapCodes) {
            const std::string badge = nokia::NokiaInputService::badgeFor(0, code);
            assert(!badge.empty());
            const std::string ch = nokia::NokiaInputService::charForMultiTap('2', 0, 0, code);
            assert(!ch.empty() && ch != "a" && ch != "A");
        }
        // Script-specific character checks
        assert(nokia::NokiaInputService::charForMultiTap('2', 0, 0, "sat") == "ᱚ");
        bool hasAssameseRra = false;
        for (int tap = 0; tap < 12; ++tap) {
            if (nokia::NokiaInputService::charForMultiTap('8', tap, 0, "as") == "ৰ") {
                hasAssameseRra = true;
                break;
            }
        }
        assert(hasAssameseRra);
        bool hasSindhiKaf = false;
        for (int tap = 0; tap < 12; ++tap) {
            if (nokia::NokiaInputService::charForMultiTap('6', tap, 0, "sd") == "ڪ") {
                hasSindhiKaf = true;
                break;
            }
        }
        assert(hasSindhiKaf);
    }

    // 10. Pure C++20 File Manager & Java/Game row icons + glossy storage bar card rendering
    {
        constexpr int32_t kW = 480;
        constexpr int32_t kH = 600;
        std::vector<uint32_t> fbIcons(static_cast<size_t>(kW * kH), 0xFF000000u);
        nokia::NokiaFbRenderState fbFm{};
        fbFm.mode = 1;
        fbFm.headerTitle = "Files";
        fbFm.softLeft = "Options";
        fbFm.softCenter = "Open";
        fbFm.softRight = "Back";
        fbFm.selectedIndex = 0;
        fbFm.rowLabels = { "Phone memory", "Apps & games", "Snake.jar", "Bounce" };
        fbFm.rowValues = { "12.0 GB / 32.0 GB (20.0 GB free)", "3 items", "64 KB", "128 KB" };
        fbFm.rowIcons = {
            static_cast<int32_t>(nokia::NokiaRowIcon::DRIVE_PHONE),
            static_cast<int32_t>(nokia::NokiaRowIcon::FOLDER_APPS),
            static_cast<int32_t>(nokia::NokiaRowIcon::FILE_JAVA_CUP),
            static_cast<int32_t>(nokia::NokiaRowIcon::APP_GAME)
        };
        fbFm.rowBarPercents = { 37, -1, -1, -1 };
        assert(core.uiRenderFramebuffer(fbIcons.data(), kW, kW, kH, fbFm));

        // Verify icon column pixels were drawn with varied colors for each row (not flat fill)
        size_t distinctIconColors = 0;
        uint32_t prevCol = fbIcons[static_cast<size_t>(110 * kW + 41)];
        for (int32_t y = 110; y < 340; y += 6) {
            const uint32_t px = fbIcons[static_cast<size_t>(y * kW + 41)];
            if (px != prevCol) {
                ++distinctIconColors;
                prevCol = px;
            }
        }
        assert(distinctIconColors > 6u);

        // Verify 5-row File Manager list (storage bar + folders) fills down cleanly near botY=532 (no 48px bottom gap)
        nokia::NokiaFbRenderState fbFm6 = fbFm;
        fbFm6.selectedIndex = 4; // highlight 5th slot so slot 4 has highlight pixels near y=480..520
        fbFm6.rowLabels = { "Phone memory", "Images", "Videos", "Music files", "Recordings", "Others" };
        fbFm6.rowValues = { "12.0 GB / 32.0 GB (20.0 GB free)", "2 items", "1 item", "4 items", "0 items", "3 items" };
        fbFm6.rowIcons = {
            static_cast<int32_t>(nokia::NokiaRowIcon::DRIVE_PHONE),
            static_cast<int32_t>(nokia::NokiaRowIcon::FOLDER_IMAGES),
            static_cast<int32_t>(nokia::NokiaRowIcon::FOLDER_VIDEOS),
            static_cast<int32_t>(nokia::NokiaRowIcon::FOLDER_MUSIC),
            static_cast<int32_t>(nokia::NokiaRowIcon::FOLDER_RECORDINGS),
            static_cast<int32_t>(nokia::NokiaRowIcon::FOLDER_OTHERS)
        };
        fbFm6.rowBarPercents = { 37, -1, -1, -1, -1, -1 };
        assert(core.uiRenderFramebuffer(fbIcons.data(), kW, kW, kH, fbFm6));
        const uint32_t screenBgPx = nokia::NokiaFramebufferRenderer::argbToRgba(fbFm6.screenBgArgb);
        // 5th slot highlight sits around y = 445..525; confirm non-background pixels at y = 510
        assert(fbIcons[static_cast<size_t>(510 * kW + 240)] != screenBgPx);
    }

    {
        assert(nokia::nokiaStringLocaleCount() == 26u);
        const auto& en = nokia::getNokiaStringTable("en");
        assert(std::string_view(en.menu) == "Menu");
        assert(std::string_view(nokia::getNokiaString("hi", nokia::NokiaStringId::Settings)).size() > 0u);
        assert(std::string_view(nokia::getNokiaString("xx", nokia::NokiaStringId::Menu)) == "Menu");
    }

    // 11. Series 40 borderless Hero screens (Live Radio, Music player, Recorder, Timer, Document)
    {
        constexpr int32_t kW = 480;
        constexpr int32_t kH = 600;
        std::vector<uint32_t> fbHero(static_cast<size_t>(kW * kH), 0xFF000000u);
        const auto countDistinctInRect = [&](int32_t x0, int32_t y0, int32_t w, int32_t h) {
            std::vector<uint32_t> uniq;
            for (int32_t y = y0; y < y0 + h; ++y) {
                for (int32_t x = x0; x < x0 + w; x += 2) {
                    const uint32_t px = fbHero[static_cast<size_t>(y * kW + x)];
                    if (std::find(uniq.begin(), uniq.end(), px) == uniq.end()) {
                        uniq.push_back(px);
                    }
                }
            }
            return uniq.size();
        };

        // Live Radio with minimalist frequency readout, subtitle, vertical tick dial, accent needle & bottom station rows
        nokia::NokiaFbRenderState radioSt{};
        radioSt.mode = 3;
        radioSt.headerTitle = "Live Radio";
        radioSt.softLeft = "Options";
        radioSt.softCenter = "Stop";
        radioSt.softRight = "Back";
        radioSt.heroStatus = "ON AIR";
        radioSt.heroSub = "Radio Mirchi 98.3";
        radioSt.heroValue = "MP3 128k";
        radioSt.heroBars = 4;
        radioSt.rowLabels = { "Output", "Region", "Stations" };
        radioSt.rowValues = { "Speaker", "India", "42 live" };
        assert(core.uiRenderFramebuffer(fbHero.data(), kW, kW, kH, radioSt));
        assert(countDistinctInRect(100, 150, 280, 180) >= 4u);

        // Music player with central album disc + note vector icon & progress bar
        nokia::NokiaFbRenderState musicSt{};
        musicSt.mode = 3;
        musicSt.headerTitle = "Music player";
        musicSt.softLeft = "Options";
        musicSt.softCenter = "Pause";
        musicSt.softRight = "Back";
        musicSt.heroStatus = "PLAYING";
        musicSt.heroSub = "Nokia Tune.mp3";
        musicSt.heroValue = "01:12/03:30";
        musicSt.heroProgress = 34;
        musicSt.heroBars = 4;
        musicSt.rowLabels = { "Track", "Repeat", "Shuffle" };
        musicSt.rowValues = { "1/4", "Off", "Off" };
        assert(core.uiRenderFramebuffer(fbHero.data(), kW, kW, kH, musicSt));
        assert(countDistinctInRect(180, 145, 120, 108) > 8u);

        // Voice Recorder with central microphone vector icon
        nokia::NokiaFbRenderState recSt{};
        recSt.mode = 3;
        recSt.headerTitle = "Recorder";
        recSt.softLeft = "Options";
        recSt.softCenter = "Stop";
        recSt.softRight = "Back";
        recSt.heroStatus = "REC AUDIO";
        recSt.heroValue = "00:14";
        recSt.heroSub = "Clips: 2 saved";
        recSt.heroBars = 4;
        assert(core.uiRenderFramebuffer(fbHero.data(), kW, kW, kH, recSt));
        assert(countDistinctInRect(180, 185, 120, 115) > 8u);

        // Countdown Timer circular dial & borderless Stopwatch + 240x320 check
        nokia::NokiaFbRenderState timerSt{};
        timerSt.mode = 3;
        timerSt.headerTitle = "Timer";
        timerSt.softLeft = "Options";
        timerSt.softCenter = "Pause";
        timerSt.softRight = "Back";
        timerSt.heroStatus = "RUNNING";
        timerSt.heroValue = "02:30";
        timerSt.heroSub = "Initial 05:00";
        timerSt.heroProgress = 50;
        assert(core.uiRenderFramebuffer(fbHero.data(), kW, kW, kH, timerSt));
        assert(countDistinctInRect(130, 190, 220, 220) > 6u);

        std::vector<uint32_t> fbSmall(static_cast<size_t>(240 * 320), 0xFF000000u);
        assert(core.uiRenderFramebuffer(fbSmall.data(), 240, 240, 320, radioSt));
        assert(core.uiRenderFramebuffer(fbSmall.data(), 240, 240, 320, musicSt));
    }

    // 12. Bluetooth HAL, MAC validation, registry eviction & Flight-mode reset
    {
        assert(nokia::NokiaOsCore::btIsValidAddress("aa:bb:cc:11:22:33"));
        assert(!nokia::NokiaOsCore::btIsValidAddress("AA:BB:CC:11:22"));
        assert(!nokia::NokiaOsCore::btIsValidAddress("GG:BB:CC:11:22:33"));
        assert(nokia::NokiaOsCore::btNormalizeAddress("  aa:bb:cc:11:22:33 ") == "AA:BB:CC:11:22:33");

        VirtualDisplayState btState;
        NokiaHalBtDevice headset{};
        std::snprintf(headset.addr, sizeof(headset.addr), "AA:BB:CC:00:00:01");
        std::snprintf(headset.name, sizeof(headset.name), "Nokia BH-105");
        headset.rssi = -52;
        headset.dev_class = NOKIA_BT_DEV_AUDIO;
        headset.paired = false;
        headset.connected = false;
        btState.btDevices.push_back(headset);

        NokiaHalBtDevice phone{};
        std::snprintf(phone.addr, sizeof(phone.addr), "AA:BB:CC:00:00:02");
        std::snprintf(phone.name, sizeof(phone.name), "Redmi Phone");
        phone.rssi = -78;
        phone.dev_class = NOKIA_BT_DEV_PHONE;
        phone.paired = false;
        phone.connected = false;
        btState.btDevices.push_back(phone);

        nokia::NokiaOsCore btCore(makeVirtualHal(btState, false, true));
        btCore.initialize(240, 320, 160);
        assert(btCore.btHwAvailable());
        assert(!btCore.btHwEnabled());
        assert(!btCore.btHwStartScan()); // Cannot scan when BT disabled

        assert(btCore.btHwSetEnabled(true));
        assert(btCore.btHwEnabled());
        assert(btCore.btHwSetName("Nokia 112FE Lab"));
        assert(btState.btName == "Nokia 112FE Lab");
        assert(btCore.btHwSetDiscoverable(true, 120u));
        assert(btState.btDiscoverable);

        assert(btCore.btHwStartScan());
        assert(btCore.btHwIsScanning());
        assert(btCore.btIsScanning());
        const int32_t synced = btCore.btHwSyncDevicesFromHal();
        assert(synced == 2);
        assert(btCore.btDiscoveredDevices().size() == 2u);
        assert(btCore.btDiscoveredDevices()[0].address == "AA:BB:CC:00:00:01"); // Stronger RSSI first

        assert(btCore.btHwPair("aa:bb:cc:00:00:01"));
        assert(btCore.btPairedDevices().size() == 1u);
        assert(btCore.btDiscoveredDevices().size() == 1u);
        assert(!btCore.btHwIsScanning()); // Pairing stops inquiry scan

        assert(btCore.btHwConnect("AA:BB:CC:00:00:01"));
        nokia::NokiaBtDeviceInfo foundDev;
        assert(btCore.btFindDevice("AA:BB:CC:00:00:01", foundDev));
        assert(foundDev.paired && foundDev.connected);

        assert(btCore.btHwSendFile("AA:BB:CC:00:00:02", "/tmp/nokia_clip.jpg"));
        assert(btState.btLastSentPath == "/tmp/nokia_clip.jpg");

        // Flight mode clears scanning + connected while keeping paired list
        nokia::NokiaConnectivityState cs = btCore.connState();
        cs.bluetoothOn = true;
        cs.flightMode = true;
        btCore.connSyncState(cs);
        assert(!btCore.btIsScanning());
        assert(btCore.btFindDevice("AA:BB:CC:00:00:01", foundDev));
        assert(foundDev.paired && !foundDev.connected);

        // Unpair removes paired status cleanly
        assert(btCore.btHwUnpair("AA:BB:CC:00:00:01"));
        assert(btCore.btPairedDevices().empty());

        // 64-entry registry cap evicts unpaired device before hitting cap
        btCore.btClearScanResults();
        nokia::NokiaBtDeviceInfo pinned{};
        pinned.address = "11:22:33:44:55:00";
        pinned.name = "Pinned Headset";
        pinned.paired = true;
        assert(btCore.btUpsertDevice(pinned));
        for (int i = 1; i <= 70; ++i) {
            nokia::NokiaBtDeviceInfo d{};
            char buf[24];
            std::snprintf(buf, sizeof(buf), "00:11:22:33:%02X:%02X", (i >> 8) & 0xFF, i & 0xFF);
            d.address = buf;
            d.name = "Scan Dev";
            d.rssi = -90 + (i % 40);
            d.paired = false;
            assert(btCore.btUpsertDevice(d));
        }
        assert(btCore.btAllDevices().size() == 64u);
        assert(btCore.btPairedDevices().size() == 1u);
        btCore.shutdownCleanly();
    }

    // -------------------------------------------------------------------------
    // 13. Wi-Fi (WLAN) & Hotspot Service Validation, Sorting, Eviction & Policy
    // -------------------------------------------------------------------------
    {
        nokia::NokiaOsCore wifiCore;
        wifiCore.initialize(240, 320, 160);
        {
            nokia::NokiaConnectivityState initWifi = wifiCore.connState();
            initWifi.wifiEnabled = true;
            wifiCore.connSyncState(initWifi);
        }

        // SSID validation & normalization
        assert(!nokia::NokiaOsCore::wifiIsValidSsid(""));
        assert(!nokia::NokiaOsCore::wifiIsValidSsid("   "));
        assert(!nokia::NokiaOsCore::wifiIsValidSsid(std::string(33, 'W')));
        assert(nokia::NokiaOsCore::wifiIsValidSsid("Nokia-5G"));
        assert(nokia::NokiaOsCore::wifiNormalizeSsid("  Nokia-5G  ") == "Nokia-5G");

        // Sorting: connected -> saved -> stronger RSSI -> alphabetical SSID
        nokia::NokiaWifiNetworkInfo openWeak{};
        openWeak.ssid = "CafeWifi";
        openWeak.rssi = -78;
        openWeak.security = nokia::NokiaWifiSecType::OPEN;
        assert(wifiCore.wifiUpsertNetwork(openWeak));

        nokia::NokiaWifiNetworkInfo savedMid{};
        savedMid.ssid = "Office-WLAN";
        savedMid.rssi = -65;
        savedMid.security = nokia::NokiaWifiSecType::WPA2_PSK;
        savedMid.saved = true;
        assert(wifiCore.wifiUpsertNetwork(savedMid));

        nokia::NokiaWifiNetworkInfo openStrong{};
        openStrong.ssid = "GuestWifi";
        openStrong.rssi = -45;
        openStrong.security = nokia::NokiaWifiSecType::WPA3_SAE;
        assert(wifiCore.wifiUpsertNetwork(openStrong));

        auto nets = wifiCore.wifiAllNetworks();
        assert(nets.size() == 3u);
        assert(nets[0].ssid == "Office-WLAN");
        assert(nets[1].ssid == "GuestWifi");
        assert(nets[2].ssid == "CafeWifi");

        // Mark connected moves network to index 0 and sets wifiConnected
        assert(wifiCore.wifiMarkConnected("CafeWifi", true));
        assert(wifiCore.wifiConnectedSsid() == "CafeWifi");
        nets = wifiCore.wifiAllNetworks();
        assert(nets[0].ssid == "CafeWifi" && nets[0].connected && nets[0].saved);
        assert(wifiCore.connState().wifiConnected);

        // Hotspot telemetry sync
        wifiCore.hotspotSyncTelemetry(2, "192.168.43.1", "");
        assert(wifiCore.hotspotClientCount() == 2);
        assert(wifiCore.hotspotGatewayIp() == "192.168.43.1");

        // Flight mode automatically clears active Wi-Fi association, scan results, & hotspot telemetry
        nokia::NokiaConnectivityState st = wifiCore.connState();
        st.flightMode = true;
        st.wifiEnabled = true;
        st.hotspotOn = true;
        wifiCore.connSyncState(st);
        assert(!wifiCore.connState().wifiEnabled);
        assert(!wifiCore.connState().wifiConnected);
        assert(!wifiCore.connState().hotspotOn);
        assert(wifiCore.wifiConnectedSsid().empty());
        assert(wifiCore.hotspotClientCount() == 0);
        assert(wifiCore.hotspotGatewayIp().empty());

        // Clear transient scan results preserves saved network, respects 64-entry cap
        st.flightMode = false;
        st.wifiEnabled = true;
        wifiCore.connSyncState(st);
        wifiCore.wifiClearScanResults();
        for (int i = 1; i <= 70; ++i) {
            nokia::NokiaWifiNetworkInfo w{};
            w.ssid = "WLAN_" + std::to_string(i);
            w.rssi = -85 + (i % 35);
            w.security = nokia::NokiaWifiSecType::WPA2_PSK;
            assert(wifiCore.wifiUpsertNetwork(w));
        }
        assert(wifiCore.wifiAllNetworks().size() == 64u);
        assert(wifiCore.wifiForgetNetwork("CafeWifi"));

        wifiCore.shutdownCleanly();
    }

    // Main menu item count parity check
    assert(nokia::NokiaUiEngine::mainMenuItemCount() == 20);

    // Pure C++20 Photo Editor Service tests
    {
        nokia::NokiaPhotoEditorService ed;
        ed.open(42);
        assert(ed.state().fileId == 42);
        assert(ed.state().activeMode == nokia::PhotoEditorMode::TOOLS);
        assert(!ed.state().hasChanges());

        // Tool cycling & mode-locked brightness draft Apply vs Discard
        assert(ed.handleKey(NOKIA_KEY_RIGHT, false, 0) == nokia::PhotoEditorKeyResult::REDRAW);
        assert(ed.state().activeToolIndex == 1); // Brightness
        assert(ed.handleKey(NOKIA_KEY_SELECT, false, 0) == nokia::PhotoEditorKeyResult::REDRAW);
        assert(ed.state().activeMode == nokia::PhotoEditorMode::BRIGHTNESS);
        assert(ed.handleKey(NOKIA_KEY_RIGHT, false, 0) == nokia::PhotoEditorKeyResult::REDRAW);
        assert(ed.state().brightness == nokia::NokiaPhotoEditorService::kBrightnessStep);
        // Discard rolls back draft only
        assert(ed.handleKey(NOKIA_KEY_SOFT_RIGHT, false, 0) == nokia::PhotoEditorKeyResult::TOAST_DISCARDED);
        assert(ed.state().activeMode == nokia::PhotoEditorMode::TOOLS);
        assert(ed.state().brightness == 0);
        // Enter again and apply
        (void)ed.handleKey(NOKIA_KEY_SELECT, false, 0);
        ed.setBrightness(999);
        assert(ed.state().brightness == nokia::NokiaPhotoEditorService::kMaxBrightness);
        assert(ed.handleKey(NOKIA_KEY_SELECT, false, 0) == nokia::PhotoEditorKeyResult::TOAST_APPLIED);
        assert(ed.state().brightness == nokia::NokiaPhotoEditorService::kMaxBrightness);
        assert(ed.state().undoStack.size() == 1u);
        ed.undo();
        assert(ed.state().brightness == 0);

        // Rotate + flip + color matrix pixel transform check (2x2 corner test)
        // Little-endian RGBA_8888: R=0x000000FF, G=0x0000FF00, B=0x00FF0000, W=0xFFFFFFFF
        const uint32_t src2x2[4] = {0xFF0000FFu, 0xFF00FF00u, 0xFFFF0000u, 0xFFFFFFFFu};
        uint32_t dst2x2[4] = {0, 0, 0, 0};
        assert(nokia::NokiaPhotoEditorService::blitTransformedRgba(
            src2x2, 2, 2, 2, dst2x2, 2, 2, 2, 0, 0, 2, 2,
            90, false, false, nokia::PhotoEditorFilter::NORMAL, 0
        ));
        // CW 90°: top-left gets old bottom-left (Blue)
        assert(dst2x2[0] == 0xFFFF0000u);
        assert(dst2x2[1] == 0xFF0000FFu);

        // Long overlay text MUST clip strictly inside photo rectangle (never bleed onto border)
        const int32_t bufW = 240;
        const int32_t bufH = 160;
        std::vector<uint32_t> clipBuf(static_cast<size_t>(bufW * bufH), 0xFF112233u);
        nokia::NokiaPhotoEditState clipState{};
        clipState.overlayText = "EXTREMELY_LONG_CAPTION_THAT_EXCEEDS_PHOTO_WIDTH_0123456789_ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        clipState.textColor = nokia::PhotoEditorTextColor::WHITE;
        clipState.textStyle = nokia::PhotoEditorTextStyle::OUTLINE;
        const int32_t px = 40;
        const int32_t py = 30;
        const int32_t pw = 160;
        const int32_t ph = 100;
        nokia::NokiaFramebufferRenderer::renderPhotoOverlayText(
            clipBuf.data(), bufW, bufW, bufH, px, py, pw, ph, clipState, false
        );
        for (int32_t y = 0; y < bufH; ++y) {
            for (int32_t x = 0; x < bufW; ++x) {
                const bool inside = (x >= px && x < px + pw && y >= py && y < py + ph);
                if (!inside) {
                    assert(clipBuf[static_cast<size_t>(y * bufW + x)] == 0xFF112233u);
                }
            }
        }

        // High-res proportional scaling check: 1280px caption must render taller than 8x cap
        std::vector<uint32_t> hiBuf(1280u * 720u, 0xFF000000u);
        nokia::NokiaPhotoEditState hiState{};
        hiState.overlayText = "Hi";
        hiState.textColor = nokia::PhotoEditorTextColor::WHITE;
        hiState.textStyle = nokia::PhotoEditorTextStyle::FILL;
        hiState.hasCustomTextPos = true;
        hiState.textX = 0.5f;
        hiState.textY = 0.5f;
        nokia::NokiaFramebufferRenderer::renderPhotoOverlayText(
            hiBuf.data(), 1280, 1280, 720, 0, 0, 1280, 720, hiState, false
        );
        int32_t minY = 720;
        int32_t maxY = -1;
        for (int32_t y = 0; y < 720; ++y) {
            for (int32_t x = 0; x < 1280; ++x) {
                if (hiBuf[static_cast<size_t>(y * 1280 + x)] != 0xFF000000u) {
                    minY = std::min(minY, y);
                    maxY = std::max(maxY, y);
                }
            }
        }
        assert(maxY > minY);
        assert((maxY - minY) >= 65); // sc=13 (> old capped sc=8 which was 56px bitmap)
    }

    // Pure C++20 NokiaImageCodec (stb_image / stb_image_write) tests
    {
        const int32_t w = 32;
        const int32_t h = 24;
        std::vector<uint32_t> img(static_cast<size_t>(w * h), 0xFF33AA55u);
        std::vector<uint8_t> pngBytes;
        std::string err;
        assert(nokia::NokiaImageCodec::encodePngToMemory(img.data(), w, w, h, pngBytes, &err));
        assert(!pngBytes.empty());

        nokia::NokiaDecodedImage decodedPng;
        assert(nokia::NokiaImageCodec::decodeMemory(pngBytes.data(), pngBytes.size(), 0, decodedPng, &err));
        assert(decodedPng.width == w && decodedPng.height == h);
        assert(decodedPng.rgbaPixels[0] == 0xFF33AA55u);

        // Downsample check
        nokia::NokiaDecodedImage down;
        assert(nokia::NokiaImageCodec::downsampleRgba(img.data(), w, w, h, 16, down));
        assert(down.width == 16 && down.height == 12);

        // Reject malformed/empty input safely
        const uint8_t garbage[8] = {1, 2, 3, 4, 5, 6, 7, 8};
        nokia::NokiaDecodedImage bad;
        assert(!nokia::NokiaImageCodec::decodeMemory(nullptr, 0, 0, bad, &err));
        assert(!nokia::NokiaImageCodec::decodeMemory(garbage, sizeof(garbage), 0, bad, &err));

        // Atomic JPEG save + reload round-trip (also exercises file:// prefix stripping)
        const std::filesystem::path tmpJpg = std::filesystem::temp_directory_path() / "nokia_codec_test.jpg";
        std::error_code ec;
        std::filesystem::remove(tmpJpg, ec);
        assert(nokia::NokiaImageCodec::saveJpegToFile(tmpJpg.string(), img.data(), w, w, h, 90, &err));
        nokia::NokiaDecodedImage reloaded;
        assert(nokia::NokiaImageCodec::decodeFile(std::string("file://") + tmpJpg.string(), 0, reloaded, &err));
        assert(reloaded.width == w && reloaded.height == h);

        // Stale expectedFileId guard: loading for fileId 1 while fileId 2 is active must be rejected
        core.editorOpen(2);
        assert(!core.editorLoadFile(tmpJpg.string(), 640, &err, 1));
        assert(core.editorLoadFile(tmpJpg.string(), 640, &err, 2));
        core.editorClearSource();

        // Transparent RGBA -> JPEG must flatten alpha over white instead of leaking garbage RGB
        std::vector<uint32_t> transImg(16u * 16u, 0x00FF00FFu); // alpha=0, magenta RGB
        std::vector<uint8_t> flatJpgBytes;
        assert(nokia::NokiaImageCodec::encodeJpegToMemory(transImg.data(), 16, 16, 16, 95, flatJpgBytes, &err));
        nokia::NokiaDecodedImage flatDecoded;
        assert(nokia::NokiaImageCodec::decodeMemory(flatJpgBytes.data(), flatJpgBytes.size(), 0, flatDecoded, &err));
        const uint32_t fp = flatDecoded.rgbaPixels[0];
        assert((fp & 0xFFu) > 240u && ((fp >> 8) & 0xFFu) > 240u && ((fp >> 16) & 0xFFu) > 240u);

        // Synthetic JPEG APP1 EXIF Orientation=6 (Rotate 90° CW): 32x24 -> 24x32
        std::vector<uint8_t> exifJpg;
        assert(nokia::NokiaImageCodec::encodeJpegToMemory(img.data(), w, w, h, 90, exifJpg, &err));
        const uint8_t app1Exif[34] = {
            0xFF, 0xE1, 0x00, 0x20, // APP1, length 32
            'E', 'x', 'i', 'f', 0x00, 0x00,
            'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08, // TIFF BE, IFD0 at offset 8
            0x00, 0x01,                                     // 1 entry
            0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, // Orientation, SHORT, count=1
            0x00, 0x06, 0x00, 0x00,                         // value = 6 (90° CW)
            0x00, 0x00                                      // padding
        };
        assert(exifJpg.size() > 4 && exifJpg[0] == 0xFF && exifJpg[1] == 0xD8);
        exifJpg.insert(exifJpg.begin() + 2, app1Exif, app1Exif + sizeof(app1Exif));
        nokia::NokiaDecodedImage oriented;
        assert(nokia::NokiaImageCodec::decodeMemory(exifJpg.data(), exifJpg.size(), 0, oriented, &err));
        assert(oriented.width == h && oriented.height == w);

        std::filesystem::remove(tmpJpg, ec);
    }

    // Core RTL export integration check (real 128x64 canvas exercising caption rendering)
    {
        nokia::NokiaSettingsState rtlSettings = core.settingsState();
        rtlSettings.languageCode = "ur";
        core.settingsSyncState(rtlSettings);
        core.editorOpen(99);
        std::vector<uint32_t> src128(128u * 64u, 0xFF202020u);
        core.editorSetOverlayTextAndMove("Hello");
        std::vector<uint32_t> outExp;
        int32_t outW = 0;
        int32_t outH = 0;
        assert(core.editorRenderExportRgba(src128.data(), 128, 128, 64, outExp, outW, outH));
        assert(outW == 128 && outH == 64);
        bool drewCaption = false;
        for (uint32_t p : outExp) {
            if (p != 0xFF202020u) { drewCaption = true; break; }
        }
        assert(drewCaption);
        core.editorClearSource();
        rtlSettings.languageCode = "en";
        core.settingsSyncState(rtlSettings);
    }

    // Pure C++20 NokiaDatabase (Bundled SQLite3 Amalgamation) tests
    {
        const std::filesystem::path tmpDb = std::filesystem::temp_directory_path() / "nokia_os_test_db.sqlite";
        std::error_code ec;
        std::filesystem::remove(tmpDb, ec);
        nokia::NokiaDatabase db;
        assert(db.open(tmpDb.string()));
        assert(db.isOpen());

        nokia::DbContact c;
        c.name = "Aarav";
        c.phone = "+919876543210";
        c.storage = "Phone";
        const int64_t cid = db.saveContact(c);
        assert(cid > 0);
        c.id = cid;
        c.email = "aarav@example.com";
        assert(db.saveContact(c) == cid);
        const auto contacts = db.listContacts();
        assert(contacts.size() == 1 && contacts[0].email == "aarav@example.com");

        nokia::DbMessage msg;
        msg.folder = "INBOX";
        msg.senderOrRecipient = "+919876543210";
        msg.body = "Namaste 🙏";
        msg.timestamp = 123456789LL;
        const int64_t mid = db.insertMessage(msg);
        assert(mid > 0);
        assert(db.markMessageRead(mid));
        const auto msgs = db.listMessages();
        assert(msgs.size() == 1 && msgs[0].isRead && msgs[0].body == "Namaste 🙏");

        const int64_t pid = db.createPlaylist("Favorites", 1000LL);
        assert(pid > 0);
        assert(db.addTrackToPlaylist(pid, 42, 0, 1001LL));
        assert(db.listPlaylists().size() == 1);
        assert(db.listPlaylistTracks().size() == 1);

        assert(db.upsertFmPreset({ 98300, "Radio Mirchi", "", 500LL }));
        assert(db.listFmPresets().size() == 1 && db.listFmPresets()[0].name == "Radio Mirchi");

        assert(db.setSetting("theme", "warm_amber"));
        assert(db.getSetting("theme") == "warm_amber");

        // Re-open from disk to prove SQLite persistence + PRAGMA user_version = 1 baseline
        assert(db.schemaVersion() == nokia::NokiaDatabase::kSchemaVersion);
        db.close();
        assert(db.open(tmpDb.string()));
        assert(db.schemaVersion() == nokia::NokiaDatabase::kSchemaVersion);
        assert(db.getSetting("theme") == "warm_amber");
        assert(db.listContacts().size() == 1);

        // Version mismatch (user_version = 99 > kSchemaVersion): must return error AND preserve existing data
        db.close();
        sqlite3* rawDb = nullptr;
        assert(sqlite3_open(tmpDb.string().c_str(), &rawDb) == SQLITE_OK && rawDb != nullptr);
        assert(sqlite3_exec(rawDb, "PRAGMA user_version = 99;", nullptr, nullptr, nullptr) == SQLITE_OK);
        sqlite3_close_v2(rawDb);
        assert(!db.open(tmpDb.string()));
        assert(!db.isOpen());
        assert(db.lastError().find("mismatch") != std::string::npos);

        // Restore matching user_version and verify zero data was deleted during mismatch
        rawDb = nullptr;
        assert(sqlite3_open(tmpDb.string().c_str(), &rawDb) == SQLITE_OK && rawDb != nullptr);
        assert(sqlite3_exec(rawDb, "PRAGMA user_version = 1;", nullptr, nullptr, nullptr) == SQLITE_OK);
        sqlite3_close_v2(rawDb);
        assert(db.open(tmpDb.string()));
        assert(db.schemaVersion() == nokia::NokiaDatabase::kSchemaVersion);
        assert(db.listContacts().size() == 1 && db.listContacts()[0].name == "Aarav");
        assert(db.listMessages().size() == 1 && db.listMessages()[0].body == "Namaste 🙏");
        assert(db.getSetting("theme") == "warm_amber");

        assert(db.resetFactoryAll());
        assert(db.listContacts().empty());
        assert(db.listMessages().empty());
        assert(db.listFmPresets().empty());
        assert(db.getSetting("theme", "fallback") == "fallback");
        db.close();
        std::filesystem::remove(tmpDb, ec);

        // Older unversioned schema (user_version = 0) with existing records:
        // transactional upgrade to user_version = 1 must preserve all old data.
        const std::filesystem::path oldDb = std::filesystem::temp_directory_path() / "nokia_os_old_ver_db.sqlite";
        std::filesystem::remove(oldDb, ec);
        sqlite3* legacyDb = nullptr;
        assert(sqlite3_open(oldDb.string().c_str(), &legacyDb) == SQLITE_OK && legacyDb != nullptr);
        const char* kLegacyInitSql =
            "CREATE TABLE contacts ("
            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
            "name TEXT NOT NULL,"
            "phone TEXT NOT NULL,"
            "phone2 TEXT NOT NULL DEFAULT '',"
            "email TEXT NOT NULL DEFAULT '',"
            "groupName TEXT NOT NULL DEFAULT 'None',"
            "speedDialKey INTEGER,"
            "storage TEXT NOT NULL DEFAULT 'Phone',"
            "extraPhonesJson TEXT NOT NULL DEFAULT ''"
            ");"
            "CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);"
            "INSERT INTO contacts(name,phone,storage) VALUES('Purana User','+919988776655','Phone');"
            "INSERT INTO settings(key,value) VALUES('theme','classic_blue');"
            "PRAGMA user_version = 0;";
        assert(sqlite3_exec(legacyDb, kLegacyInitSql, nullptr, nullptr, nullptr) == SQLITE_OK);
        sqlite3_close_v2(legacyDb);

        assert(db.open(oldDb.string()));
        assert(db.schemaVersion() == nokia::NokiaDatabase::kSchemaVersion);
        const auto preservedContacts = db.listContacts();
        assert(preservedContacts.size() == 1 && preservedContacts[0].name == "Purana User");
        assert(preservedContacts[0].phone == "+919988776655");
        assert(db.getSetting("theme") == "classic_blue");
        db.close();
        std::filesystem::remove(oldDb, ec);
    }

    // Phase C: Pure C++ Multi-Tap, T9, Symbol Picker & Master OS Runtime tests
    {
        // core was powered off by core.shutdownCleanly() at line 320; wake it before dispatching keys
        core.setLifecycleState(nokia::OsLifecycleState::READY);
        std::string committed;
        core.osOpenTextInput(nokia::TextInputConfig{"Compose", "", "Type here", nokia::NokiaInputService::kTypeText, 128, true, true, "en"},
                             [&](const std::string& val) { committed = val; });
        assert(core.osRuntime().inputController().isOpen());

        // Multi-tap '4' twice quickly -> "H" -> "I", then wait >900ms, then '4' twice lower/auto
        core.osOnKey(NOKIA_KEY_NUM_4, false, 0, false, 100ULL);
        core.osOnKey(NOKIA_KEY_NUM_4, false, 0, false, 250ULL);
        assert(core.osRuntime().inputController().text() == "H");
        core.osOnKey(NOKIA_KEY_HASH, false, 0, false, 400ULL); // Abc -> abc
        core.osOnKey(NOKIA_KEY_NUM_4, false, 0, false, 450ULL);
        core.osOnKey(NOKIA_KEY_NUM_4, false, 0, false, 550ULL);
        core.osOnKey(NOKIA_KEY_NUM_4, false, 0, false, 650ULL);
        assert(core.osRuntime().inputController().text() == "Hi");

        // Open Full-Screen Symbol Picker via '*', select emoji, and grapheme-safe backspace
        core.osOnKey(NOKIA_KEY_STAR, false, 0, false, 1700ULL);
        assert(core.osRuntime().inputController().isSymbolPickerOpen());
        // Render Mode 8 (Full-Screen Edge-to-Edge Symbol Picker)
        std::vector<uint32_t> fb(240u * 320u, 0u);
        assert(core.osRenderFramebuffer(fb.data(), 240, 240, 320));
        // Switch tab to Symbol and back to Emoji, pick ❤️ (index 18) and insert cleanly
        core.osOnKey(NOKIA_KEY_RIGHT, false, 0, false, 1800ULL); // moves across grid
        core.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 1850ULL);
        assert(!core.osRuntime().inputController().isSymbolPickerOpen());
        assert(core.osRuntime().inputController().text().size() > 2u);
        // Render Mode 10 (Text Input Editor with emoji)
        assert(core.osRenderFramebuffer(fb.data(), 240, 240, 320));

        // Backspace deletes entire multi-byte emoji grapheme cleanly with zero corrupt '?'
        core.osOnKey(NOKIA_KEY_SOFT_RIGHT, false, 0, false, 1900ULL);
        assert(core.osRuntime().inputController().text() == "Hi");

        // '#' cycles strictly abc -> ABC -> 123 -> Abc (no T9 mode anywhere)
        core.osOnKey(NOKIA_KEY_HASH, false, 0, false, 2000ULL); // ABC
        assert(core.osRuntime().inputController().inputMode() == nokia::NokiaInputService::kModeAbcUpper);
        core.osOnKey(NOKIA_KEY_HASH, false, 0, false, 2050ULL); // 123
        assert(core.osRuntime().inputController().inputMode() == nokia::NokiaInputService::kModeNumeric);
        core.osOnKey(NOKIA_KEY_HASH, false, 0, false, 2100ULL); // Abc
        assert(core.osRuntime().inputController().inputMode() == nokia::NokiaInputService::kModeAbcTitle);
        core.osOnKey(NOKIA_KEY_HASH, false, 0, false, 2150ULL); // abc
        assert(core.osRuntime().inputController().inputMode() == nokia::NokiaInputService::kModeAbcLower);
        core.osOnKey(NOKIA_KEY_NUM_0, false, 0, false, 2200ULL); // space after "Hi"
        core.osOnKey(NOKIA_KEY_NUM_6, false, 0, false, 2250ULL); // 'm'
        assert(core.osRuntime().inputController().t9Candidates().empty());
        assert(core.osRenderFramebuffer(fb.data(), 240, 240, 320));
        core.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 2300ULL); // confirm text input
        assert(!core.osRuntime().inputController().isOpen());
        assert(committed == "Hi m");

        // Master Navigation & Dialer -> Active Call -> End logs call in NokiaDatabase
        assert(core.uiCurrentRoute() == "standby");
        core.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3000ULL); // open Main Menu
        assert(core.uiCurrentRoute() == "main_menu");
        core.osOnKey(NOKIA_KEY_END, false, 0, false, 3100ULL); // back to Standby
        assert(core.uiCurrentRoute() == "standby");

        core.osOnKey(NOKIA_KEY_NUM_1, false, 0, false, 3200ULL);
        core.osOnKey(NOKIA_KEY_NUM_2, false, 0, false, 3250ULL);
        core.osOnKey(NOKIA_KEY_NUM_3, false, 0, false, 3300ULL);
        assert(core.uiCurrentRoute() == "dialer");
        core.osOnKey(NOKIA_KEY_CALL, false, 0, false, 3400ULL); // connect call
        assert(core.osRenderFramebuffer(fb.data(), 240, 240, 320));
        core.osOnKey(NOKIA_KEY_END, false, 0, false, 6400ULL); // end 3s call
        assert(!core.db().listCallLogs().empty());
        assert(core.db().listCallLogs()[0].number == "123");

        // Keyguard Lock & Unlock via SOFT_LEFT + *
        core.osOnKey(NOKIA_KEY_END, true, 0, false, 7000ULL); // open Power Options
        core.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 7050ULL);
        core.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 7100ULL);
        core.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 7150ULL); // "Lock keypad"
        core.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 7200ULL);
        assert(core.osRuntime().isKeypadLocked());
        core.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 7300ULL);
        core.osOnKey(NOKIA_KEY_STAR, false, 0, false, 7400ULL);
        assert(!core.osRuntime().isKeypadLocked());
    }

    // Phase D: Full 4-Domain C++ OS Apps + Host Surface Mode Lifecycle
    {
        struct HostSurfaceProbe {
            VirtualDisplayState hw{};
            NokiaHostSurfaceMode lastMode = NOKIA_HOST_SURFACE_NONE;
            std::string lastArg;
            int modeChanges = 0;
            int actionRequests = 0;
        } probe;

        auto hal = makeVirtualHal(probe.hw, true, true);
        hal.user_ctx = &probe;
        hal.host.set_surface_mode = [](void* ctx, NokiaHostSurfaceMode mode, const char* arg, bool, bool) {
            auto* p = static_cast<HostSurfaceProbe*>(ctx);
            p->lastMode = mode;
            p->lastArg = arg ? arg : "";
            p->modeChanges++;
        };
        hal.host.request_action = [](void* ctx, NokiaHostAction, const char*, const char*) -> bool {
            static_cast<HostSurfaceProbe*>(ctx)->actionRequests++;
            return true;
        };

        nokia::NokiaOsCore appCore(hal);
        appCore.initialize(240, 320, 160);
        std::vector<uint32_t> fb(240u * 320u, 0u);

        // 1. Contacts & Messaging (save contact in SQLite -> render Contacts & Messaging)
        nokia::DbContact c{};
        c.name = "Meera";
        c.phone = "+919900112233";
        c.storage = "Phone";
        assert(appCore.db().saveContact(c) > 0);
        appCore.osRuntime().navigateToRoute("contacts_list");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osRuntime().navigateToRoute("messaging_home");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osRuntime().navigateToRoute("call_register");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));

        // 2. Settings & Connectivity
        appCore.osRuntime().navigateToRoute("settings_home");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osRuntime().navigateToRoute("connectivity");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));

        // 3. Media, Camera HUD -> triggers NOKIA_HOST_SURFACE_CAMERA_STILL, popBack resets NONE
        appCore.osRuntime().navigateToRoute("camera");
        assert(appCore.osActiveSurfaceMode() == NOKIA_HOST_SURFACE_CAMERA_STILL);
        assert(probe.lastMode == NOKIA_HOST_SURFACE_CAMERA_STILL);
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osOnKey(NOKIA_KEY_SOFT_RIGHT, false, 0, false, 8100ULL);
        assert(appCore.osActiveSurfaceMode() == NOKIA_HOST_SURFACE_NONE);
        assert(probe.lastMode == NOKIA_HOST_SURFACE_NONE);

        // 4. Organiser: Calculator key evaluation, Calendar Month Mode 5, Playable J2ME Mode 7
        appCore.osRuntime().navigateToRoute("calculator");
        appCore.osOnKey(NOKIA_KEY_NUM_7, false, 0, false, 8200ULL);
        appCore.osOnKey(NOKIA_KEY_RIGHT, false, 0, false, 8250ULL);
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));

        appCore.osRuntime().navigateToRoute("calendar_month");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));

        appCore.osRuntime().navigateToRoute("j2me_runner");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osTick(8600ULL);
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));

        // 5. Web Browser View -> triggers NOKIA_HOST_SURFACE_BROWSER_WEBVIEW & tracks nav events
        appCore.osRuntime().navigateToRoute("web_browser_view");
        assert(appCore.osActiveSurfaceMode() == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW);
        assert(probe.lastMode == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW);
        appCore.osBrowserNavigationEvent("https://example.org", "Example Domain", 100);
        assert(appCore.osActiveSurfaceArg() == "https://example.org");
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osRuntime().popToStandbyAndSync();
        assert(appCore.osActiveSurfaceMode() == NOKIA_HOST_SURFACE_NONE);
        assert(probe.lastMode == NOKIA_HOST_SURFACE_NONE);

        // 6. Phase E Regression Checks:
        // 6a. Keyguard emergency dial (112 + Call unlocks and starts call)
        appCore.osRuntime().setKeypadLocked(true);
        appCore.osOnKey(NOKIA_KEY_NUM_1, false, 0, false, 9000ULL);
        appCore.osOnKey(NOKIA_KEY_NUM_1, false, 0, false, 9020ULL);
        appCore.osOnKey(NOKIA_KEY_NUM_2, false, 0, false, 9040ULL);
        assert(appCore.osRenderFramebuffer(fb.data(), 240, 240, 320));
        appCore.osOnKey(NOKIA_KEY_CALL, false, 0, false, 9060ULL);
        assert(!appCore.osRuntime().isKeypadLocked());
        appCore.osOnKey(NOKIA_KEY_END, false, 0, false, 10060ULL); // end emergency call

        // 6b. MMS / AUDIO row 2 opens attachment picker (not sending accidentally) & MESSAGE_SEND_TO dispatches EMAIL SMTP
        appCore.osRuntime().navigateToRoute("message_compose_audio");
        const int prevActions = probe.actionRequests;
        appCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 10100ULL);
        appCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 10120ULL); // row 2 = Attachment
        appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10140ULL);
        assert(probe.actionRequests == prevActions + 1);
        assert(appCore.uiCurrentRoute() == "message_compose");
        appCore.osRuntime().popToStandbyAndSync();

        // 6c. Selecting 2nd audio/video track from DB opens exact track (not track[0])
        nokia::DbFileItem a1{}; a1.name = "Song1.mp3"; a1.folder = "Music"; a1.mimeType = "audio/mpeg"; a1.resourceKey = "/tmp/song1.mp3"; a1.createdAt = 200;
        nokia::DbFileItem a2{}; a2.name = "Song2.mp3"; a2.folder = "Music"; a2.mimeType = "audio/mpeg"; a2.resourceKey = "/tmp/song2.mp3"; a2.createdAt = 100;
        const int64_t id1 = appCore.db().insertFile(a1);
        const int64_t id2 = appCore.db().insertFile(a2);
        assert(id1 > 0 && id2 > 0);
        appCore.osRuntime().navigateToRoute("gallery_home");
        appCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 10200ULL);
        appCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 10220ULL); // Music
        appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10240ULL);
        appCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 10260ULL); // Song2.mp3
        appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10280ULL);
        assert(appCore.uiCurrentRoute() == "music_player");
        assert(appCore.musicState().activeFileId == id2);
        assert(appCore.musicState().currentIndex == 1);

        // 6d. FM Radio keeps playback alive when leaving via Back
        appCore.osRuntime().navigateToRoute("fm_radio");
        appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10300ULL);
        assert(appCore.radioPlayState() == nokia::RadioPlayState::PLAYING);
        appCore.osOnKey(NOKIA_KEY_SOFT_RIGHT, false, 0, false, 10320ULL);
        assert(appCore.radioPlayState() == nokia::RadioPlayState::PLAYING);

        // 6e. kTypeTime initialText ("07:00") accepts direct digit replacement -> "09:30"
        std::string alarmTimeOut;
        appCore.osOpenTextInput(
            nokia::TextInputConfig{"Alarm time", "07:00", "HH:MM", nokia::NokiaInputService::kTypeTime, 5, false, false, "en"},
            [&](const std::string& val) { alarmTimeOut = val; }
        );
        appCore.osOnKey(NOKIA_KEY_NUM_0, false, 0, false, 10400ULL);
        appCore.osOnKey(NOKIA_KEY_NUM_9, false, 0, false, 10420ULL);
        appCore.osOnKey(NOKIA_KEY_NUM_3, false, 0, false, 10440ULL);
        appCore.osOnKey(NOKIA_KEY_NUM_0, false, 0, false, 10460ULL);
        appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10480ULL);
        assert(alarmTimeOut == "09:30");

        // 6f. Long multiline input scrolls cleanly in Mode 10 framebuffer render
        appCore.osOpenTextInput(
            nokia::TextInputConfig{
                "Note",
                "Line 1\nLine 2\nLine 3\nLine 4\nLine 5\nLine 6\nLine 7\nLine 8\nLine 9\nLine 10 😄",
                "Write note",
                nokia::NokiaInputService::kTypeText,
                512,
                true,
                true,
                "en"
            },
            nullptr
        );
        std::vector<uint32_t> fb480(480u * 600u, 0u);
        assert(appCore.osRenderFramebuffer(fb480.data(), 480, 480, 600));
        appCore.osOnKey(NOKIA_KEY_END, false, 0, false, 10500ULL);

        // 6g. OS_NAME == "Nokia S40", C++/HAL-free About phone & SW update, and read-only HAL IMEI ("Unavailable" when missing)
        assert(std::string(nokia::OS_NAME) == "Nokia S40");
        assert(appCore.osRuntime().readHalImei() == "Unavailable");
        appCore.osRuntime().navigateToRoute("device_info");
        {
            nokia::NokiaFbRenderState devState;
            appCore.osRuntime().buildRenderState(devState, 240, 320);
            assert(devState.rowValues.size() >= 3);
            assert(devState.rowValues[1] == "Nokia S40");
            assert(devState.rowValues[2] == "Unavailable");
            for (const auto& lbl : devState.rowLabels) {
                assert(lbl.find("C++") == std::string::npos && lbl.find("HAL") == std::string::npos);
            }
            for (const auto& val : devState.rowValues) {
                assert(val.find("C++") == std::string::npos && val.find("HAL") == std::string::npos);
            }
        }
        appCore.osRuntime().navigateToRoute("software_update");
        {
            nokia::NokiaFbRenderState swState;
            appCore.osRuntime().buildRenderState(swState, 240, 320);
            assert(!swState.rowValues.empty() && swState.rowValues[0] == "Nokia S40");
            for (const auto& val : swState.rowValues) {
                assert(val.find("C++") == std::string::npos && val.find("HAL") == std::string::npos);
            }
        }
        {
            auto halWithImei = makeVirtualHal(probe.hw, true, true);
            halWithImei.telephony.get_imei = [](void*, char* outImei, size_t maxLen) -> bool {
                if (!outImei || maxLen < 16u) return false;
                std::snprintf(outImei, maxLen, "%s", "490154203237518");
                return true;
            };
            nokia::NokiaOsCore imeiCore(halWithImei);
            imeiCore.initialize(240, 320, 160);
            assert(imeiCore.osRuntime().readHalImei() == "490154203237518");
            imeiCore.osRuntime().showImeiDialog();
            nokia::NokiaFbRenderState imeiState;
            imeiCore.osRuntime().buildRenderState(imeiState, 240, 320);
            assert(imeiState.dialogMessage == "IMEI: 490154203237518\nOS: Nokia S40");
            imeiCore.shutdownCleanly();
        }

        {
            const std::filesystem::path badDb = std::filesystem::temp_directory_path() / "nokia_os_init_mismatch.sqlite";
            std::error_code badEc;
            std::filesystem::remove(badDb, badEc);
            sqlite3* badRaw = nullptr;
            assert(sqlite3_open(badDb.string().c_str(), &badRaw) == SQLITE_OK && badRaw != nullptr);
            assert(sqlite3_exec(badRaw, "CREATE TABLE contacts(id INTEGER PRIMARY KEY, name TEXT, phone TEXT); INSERT INTO contacts VALUES(1,'KeepMe','123'); PRAGMA user_version = 99;", nullptr, nullptr, nullptr) == SQLITE_OK);
            sqlite3_close_v2(badRaw);

            nokia::NokiaOsCore badCore(hal);
            assert(!badCore.openDatabase(badDb.string()));
            badCore.initialize(240, 320, 160);
            assert(!badCore.db().isOpen());
            assert(badCore.db().lastError().find("mismatch") != std::string::npos);
            nokia::NokiaFbRenderState errState;
            badCore.osRuntime().buildRenderState(errState, 240, 320);
            assert(errState.dialogMessage.find("mismatch") != std::string::npos);
            badCore.shutdownCleanly();
            std::filesystem::remove(badDb, badEc);
        }

        // 6h. Reset / Confirm dialog softkeys, camera HUD flush viewfinder, video/voice recorder pause & cleanup
        {
            auto countFolderFiles = [](const nokia::NokiaDatabase& db, const std::string& folder) -> size_t {
                size_t cnt = 0;
                for (const auto& f : db.listFiles()) {
                    if (f.folder == folder) ++cnt;
                }
                return cnt;
            };

            // Info-only dialog -> Left empty, Center "OK", Right "Cancel"
            appCore.osRuntime().showImeiDialog();
            assert(appCore.uiActiveOverlay() == static_cast<int32_t>(nokia::NokiaUiOverlayType::DIALOG));
            assert(appCore.uiCurrentSoftkeys().left.empty());
            assert(appCore.uiCurrentSoftkeys().center == "OK");
            assert(appCore.uiCurrentSoftkeys().right == "Cancel");
            // SOFT_LEFT must not dismiss or confirm
            appCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 10600ULL);
            assert(appCore.uiActiveOverlay() == static_cast<int32_t>(nokia::NokiaUiOverlayType::DIALOG));
            appCore.osOnKey(NOKIA_KEY_SOFT_RIGHT, false, 0, false, 10610ULL);
            assert(appCore.uiActiveOverlay() == static_cast<int32_t>(nokia::NokiaUiOverlayType::NONE));

            // Reset factory confirm dialog -> Left empty, Center "Yes", Right "Cancel"
            appCore.osRuntime().navigateToRoute("restore_factory");
            appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10620ULL);
            assert(appCore.uiActiveOverlay() == static_cast<int32_t>(nokia::NokiaUiOverlayType::DIALOG));
            assert(appCore.uiCurrentSoftkeys().left.empty());
            assert(appCore.uiCurrentSoftkeys().center == "Yes");
            assert(appCore.uiCurrentSoftkeys().right == "Cancel");
            // Left softkey must be ignored
            appCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 10630ULL);
            assert(appCore.uiActiveOverlay() == static_cast<int32_t>(nokia::NokiaUiOverlayType::DIALOG));
            // Center SELECT confirms and dismisses
            appCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 10640ULL);
            assert(appCore.uiActiveOverlay() == static_cast<int32_t>(nokia::NokiaUiOverlayType::NONE));
            appCore.osRuntime().popToStandbyAndSync();

            // Camera HUD at 480x600: transparent viewfinder reaches right down to softY (532) with zero bottom bar
            auto camHal = makeVirtualHal(probe.hw, true, true);
            const std::filesystem::path recRoot = std::filesystem::temp_directory_path() / "nokia_rec_test_root";
            std::error_code recEc;
            std::filesystem::remove_all(recRoot, recEc);
            std::filesystem::create_directories(recRoot / "Recordings", recEc);
            std::filesystem::create_directories(recRoot / "Videos", recEc);
            std::filesystem::create_directories(recRoot / "Images", recEc);

            struct RecMockState {
                std::string activeWavPath;
                bool active = false;
                bool paused = false;
                bool radioPausedMusic = false;
            };
            static RecMockState recMock;
            recMock = RecMockState{};
            camHal.audio.rec_start = [](void*, const char* outPath) -> bool {
                if (!outPath) return false;
                recMock.activeWavPath = outPath;
                recMock.active = true;
                recMock.paused = false;
                std::FILE* fp = std::fopen(outPath, "wb");
                if (!fp) return false;
                std::string dummy(128, 'A');
                std::fwrite(dummy.data(), 1, dummy.size(), fp);
                std::fclose(fp);
                return true;
            };
            camHal.audio.rec_pause = [](void*, bool paused) -> bool {
                if (!recMock.active) return false;
                recMock.paused = paused;
                return true;
            };
            camHal.audio.rec_stop = [](void*) -> bool {
                recMock.active = false;
                recMock.paused = false;
                return true;
            };
            camHal.media.open = [](void*, const char*, NokiaMediaKind) -> bool { return true; };
            camHal.media.play = [](void*) -> bool { return true; };
            camHal.media.pause = [](void*) -> bool { recMock.radioPausedMusic = true; return true; };

            nokia::NokiaOsCore camMediaCore(camHal);
            camMediaCore.initialize(480, 600, 240);
            camMediaCore.fsSetStorageRoot(nokia::NokiaStorageVolume::PHONE, recRoot.string(), true);

            camMediaCore.osRuntime().navigateToRoute("camera_app");
            assert(camMediaCore.osRenderFramebuffer(fb480.data(), 480, 480, 600));
            // Pixel directly above softkey bar (y = 530, x = 240) must remain transparent (alpha == 0)
            const uint32_t aboveSoftPx = fb480[static_cast<size_t>(530) * 480u + 240u];
            assert(((aboveSoftPx >> 24) & 0xFFu) == 0u);

            // Video Recorder: pause/resume swaps Left Softkey Pause <-> Resume, DB row added ONLY after stop
            camMediaCore.osRuntime().navigateToRoute("video_recorder");
            camMediaCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 11000ULL);
            assert(camMediaCore.cameraState().recording);
            assert(!camMediaCore.cameraState().recordingPaused);
            assert(countFolderFiles(camMediaCore.db(), "Videos") == 0);
            {
                nokia::NokiaFbRenderState recSt;
                camMediaCore.osRuntime().buildRenderState(recSt, 480, 600);
                assert(recSt.softLeft == "Pause");
                assert(recSt.softCenter == "Stop");
            }
            camMediaCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 11100ULL);
            assert(camMediaCore.cameraState().recordingPaused);
            {
                nokia::NokiaFbRenderState recSt;
                camMediaCore.osRuntime().buildRenderState(recSt, 480, 600);
                assert(recSt.softLeft == "Resume");
            }
            camMediaCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 11200ULL);
            assert(!camMediaCore.cameraState().recordingPaused);
            camMediaCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 11300ULL);
            assert(!camMediaCore.cameraState().recording);
            assert(countFolderFiles(camMediaCore.db(), "Videos") == 1);

            // Voice Recorder: Pause -> Resume -> Back cleans up abandoned WAV file and restores softkeys
            camMediaCore.osRuntime().navigateToRoute("voice_recorder");
            camMediaCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 12000ULL);
            assert(recMock.active && !recMock.paused);
            const std::string abortedWav = recMock.activeWavPath;
            assert(!abortedWav.empty() && std::filesystem::exists(abortedWav));
            {
                nokia::NokiaFbRenderState vrSt;
                camMediaCore.osRuntime().buildRenderState(vrSt, 480, 600);
                assert(vrSt.softLeft == "Pause");
                assert(vrSt.softCenter == "Stop");
                assert(vrSt.softRight == "Discard");
            }
            camMediaCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 12100ULL);
            assert(recMock.paused);
            {
                nokia::NokiaFbRenderState vrSt;
                camMediaCore.osRuntime().buildRenderState(vrSt, 480, 600);
                assert(vrSt.softLeft == "Resume");
            }
            // Exit screen while paused -> stops recorder & removes partial WAV
            camMediaCore.osRuntime().popBackAndSync();
            assert(!recMock.active);
            assert(!std::filesystem::exists(abortedWav));

            // Next recording stopped normally restores softkeys & saves DB entry
            camMediaCore.osRuntime().navigateToRoute("voice_recorder");
            camMediaCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 12500ULL);
            const std::string savedWav = recMock.activeWavPath;
            camMediaCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 12800ULL);
            assert(!recMock.active);
            assert(std::filesystem::exists(savedWav));
            assert(countFolderFiles(camMediaCore.db(), "Recordings") == 1);
            {
                nokia::NokiaFbRenderState vrSt;
                camMediaCore.osRuntime().buildRenderState(vrSt, 480, 600);
                assert(vrSt.softLeft == "Options");
                assert(vrSt.softCenter == "Record");
                assert(vrSt.softRight == "Back");
            }

            // Starting Radio pauses active Music Player
            assert(camMediaCore.musicOpen(1, savedWav, "clip.wav", 0));
            assert(camMediaCore.musicPlay());
            assert(camMediaCore.musicState().playState == NOKIA_MEDIA_PLAYING);
            camMediaCore.osRuntime().navigateToRoute("fm_radio");
            camMediaCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 13000ULL);
            assert(recMock.radioPausedMusic);
            assert(camMediaCore.musicState().playState == NOKIA_MEDIA_PAUSED);

            camMediaCore.shutdownCleanly();
            std::filesystem::remove_all(recRoot, recEc);
        }

        // 6i. Audit regressions: Online Radio stream wiring, Browser settings push, EQ preset 5 push,
        // Fast boot duration, Timer/Stopwatch guards, Built-in J2ME Remove gating, Draft dedup & live email Date
        {
            struct AuditMockState {
                VirtualDisplayState hw{};
                int eqPresetPushed = -1;
                std::string lastRadioUrl;
                int radioPlayCalls = 0;
                int radioStopCalls = 0;
                std::string lastBrowserConfig;
                std::string lastEmailRfc;
                bool recStoppedOnPowerOff = false;
                uint64_t fakeEpochMs = 1798761600000ULL; // 2027-01-01T00:00:00Z
            };
            static AuditMockState auditMock;
            auditMock = AuditMockState{};

            const std::filesystem::path auditDb = std::filesystem::temp_directory_path() / "nokia_audit_reg.sqlite";
            const std::filesystem::path auditRoot = std::filesystem::temp_directory_path() / "nokia_audit_root";
            std::error_code aEc;
            std::filesystem::remove(auditDb, aEc);
            std::filesystem::remove_all(auditRoot, aEc);
            std::filesystem::create_directories(auditRoot / "Recordings", aEc);

            auto auditHal = makeVirtualHal(auditMock.hw, true, true);
            auditHal.timer.epoch_ms = [](void*) -> uint64_t { return auditMock.fakeEpochMs; };
            auditHal.audio.set_eq_preset = [](void*, int32_t preset) -> bool {
                auditMock.eqPresetPushed = preset;
                return true;
            };
            auditHal.audio.rec_start = [](void*, const char* outPath) -> bool {
                if (!outPath) return false;
                std::FILE* fp = std::fopen(outPath, "wb");
                if (!fp) return false;
                std::string dummy(128, 'A');
                std::fwrite(dummy.data(), 1, dummy.size(), fp);
                std::fclose(fp);
                return true;
            };
            auditHal.audio.rec_stop = [](void*) -> bool {
                auditMock.recStoppedOnPowerOff = true;
                return true;
            };
            auditHal.radio.play_stream = [](void*, const char* url) -> bool {
                auditMock.lastRadioUrl = url ? url : "";
                auditMock.radioPlayCalls++;
                return true;
            };
            auditHal.radio.stop_stream = [](void*) {
                auditMock.radioStopCalls++;
            };
            auditHal.host.request_action = [](void*, NokiaHostAction action, const char* arg1, const char* arg2) -> bool {
                if (action == NOKIA_HOST_ACT_BROWSER_CMD && arg1 && std::string(arg1) == "config" && arg2) {
                    auditMock.lastBrowserConfig = arg2;
                }
                return true;
            };
            auditHal.mail.send_smtp = [](void*, const char*, int32_t, int32_t, const char*, const char*, const char*, const char*, const char* rfc) -> bool {
                auditMock.lastEmailRfc = rfc ? rfc : "";
                return true;
            };

            // Pre-seed DB with eq_preset=5 (Bass Boost) & boot_mode_pref=1 (Fast boot)
            {
                nokia::NokiaOsCore seedCore(auditHal);
                assert(seedCore.openDatabase(auditDb.string()));
                seedCore.initialize(240, 320, 160);
                seedCore.db().setSetting("eq_preset", "5");
                seedCore.db().setSetting("boot_mode_pref", "1");
                seedCore.db().setSetting("screen_timeout_sec", "10");
                seedCore.shutdownCleanly();
            }

            nokia::NokiaOsCore auditCore(auditHal);
            assert(auditCore.openDatabase(auditDb.string()));
            auditCore.initialize(240, 320, 160);
            auditCore.fsSetStorageRoot(nokia::NokiaStorageVolume::PHONE, auditRoot.string(), true);

            // 1. EQ Preset 5 persisted & pushed to HAL on boot
            assert(auditMock.eqPresetPushed == 5);

            // 2. Fast boot finishes at 350ms (instead of waiting 1100ms)
            auditCore.osOnKey(NOKIA_KEY_END, true, 0, false, 2000ULL);
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 2020ULL); // Restart
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 2040ULL);
            assert(auditCore.lifecycleState() == nokia::OsLifecycleState::BOOTING);
            auditCore.osTick(2300ULL); // 2040 + 260ms < 350ms -> still BOOTING
            assert(auditCore.lifecycleState() == nokia::OsLifecycleState::BOOTING);
            auditCore.osTick(2400ULL); // 2040 + 360ms >= 350ms -> READY
            assert(auditCore.lifecycleState() == nokia::OsLifecycleState::READY);

            // 3. Online FM Radio calls play_stream / switches station / calls stop_stream
            auditCore.radioSetStations({
                {"1", "StationOne", "IN", "MP3", "https://stream.example/1.mp3", 128},
                {"2", "StationTwo", "IN", "MP3", "https://stream.example/2.mp3", 128}
            });
            auditCore.osRuntime().navigateToRoute("fm_radio");
            auditCore.osOnKey(NOKIA_KEY_HASH, false, 0, false, 3000ULL); // Switch to Internet Radio
            assert(auditCore.radioTunerMode() == nokia::RadioTunerMode::ONLINE);
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3020ULL);
            assert(auditMock.radioPlayCalls == 1 && auditMock.lastRadioUrl == "https://stream.example/1.mp3");
            auditCore.osOnKey(NOKIA_KEY_RIGHT, false, 0, false, 3040ULL);
            assert(auditMock.radioPlayCalls == 2 && auditMock.lastRadioUrl == "https://stream.example/2.mp3");
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3060ULL);
            assert(auditMock.radioStopCalls == 1 && auditCore.radioPlayState() == nokia::RadioPlayState::STOPPED);
            auditCore.osRuntime().popToStandbyAndSync();

            // 4. Browser settings push config on toggle & open
            auditCore.osRuntime().navigateToRoute("browser_settings");
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3100ULL); // toggle JS -> false
            assert(auditMock.lastBrowserConfig.find("js=0") != std::string::npos);
            auditMock.lastBrowserConfig.clear();
            auditCore.osRuntime().navigateToRoute("web_browser_view");
            assert(auditMock.lastBrowserConfig.find("js=0") != std::string::npos);
            auditCore.osRuntime().popToStandbyAndSync();

            // 5. Timer locked while running & Stopwatch empty lap guard
            auditCore.osRuntime().navigateToRoute("countdown_timer");
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3200ULL); // Start timer (300s)
            auditCore.osOnKey(NOKIA_KEY_UP, false, 0, false, 3220ULL);     // Ignored while running
            {
                nokia::NokiaFbRenderState tmSt;
                auditCore.osRuntime().buildRenderState(tmSt, 240, 320);
                assert(tmSt.heroValue == "05:00");
            }
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3240ULL); // Pause
            auditCore.osRuntime().navigateToRoute("stopwatch");
            {
                nokia::NokiaFbRenderState swSt;
                auditCore.osRuntime().buildRenderState(swSt, 240, 320);
                assert(swSt.softLeft.empty()); // Cannot lap at 00:00.0
            }
            auditCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 3260ULL);
            {
                nokia::NokiaFbRenderState swSt;
                auditCore.osRuntime().buildRenderState(swSt, 240, 320);
                assert(swSt.rowLabels.empty());
            }
            auditCore.osRuntime().popToStandbyAndSync();

            // 6. Built-in J2ME app options hide "Remove", user app shows & removes
            auditCore.osRuntime().navigateToRoute("app_category");
            auditCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 3300ULL);
            {
                nokia::NokiaFbRenderState optSt;
                auditCore.osRuntime().buildRenderState(optSt, 240, 320);
                for (const auto& lbl : optSt.rowLabels) {
                    assert(lbl != "Remove");
                }
            }
            auditCore.osOnKey(NOKIA_KEY_SOFT_RIGHT, false, 0, false, 3320ULL);
            auditCore.osRuntime().popToStandbyAndSync();

            // 7. Draft edit/send deduplication + non-2026 RFC5322 email Date header
            auditCore.db().setSetting("smtp_email", "me@nokia.test");
            auditCore.db().setSetting("smtp_host", "smtp.nokia.test");
            auditCore.db().setSetting("smtp_user", "me@nokia.test");
            auditCore.db().setSetting("smtp_pass", "secret");
            auditCore.osRuntime().loadSettingsFromDb();

            nokia::DbMessage draftSeed;
            draftSeed.folder = "DRAFTS";
            draftSeed.senderOrRecipient = "friend@nokia.test";
            draftSeed.subject = "Hello";
            draftSeed.body = "Initial";
            draftSeed.type = "EMAIL";
            draftSeed.isRead = true;
            assert(auditCore.db().insertMessage(draftSeed) > 0);

            auditCore.osRuntime().navigateToRoute("message_folder_drafts");
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3400ULL); // Opens draft in compose
            assert(auditCore.uiCurrentRoute() == "message_compose");
            // Save to Drafts again via Options -> Save to Drafts (index 3)
            auditCore.osOnKey(NOKIA_KEY_SOFT_LEFT, false, 0, false, 3420ULL);
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 3430ULL);
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 3440ULL);
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 3450ULL);
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3460ULL);
            size_t draftsCount = 0;
            for (const auto& m : auditCore.db().listMessages()) {
                if (m.folder == "DRAFTS") ++draftsCount;
            }
            assert(draftsCount == 1); // No duplicate!

            // Send Email via row 3 ("Send")
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 3480ULL);
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 3490ULL);
            auditCore.osOnKey(NOKIA_KEY_DOWN, false, 0, false, 3500ULL);
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 3510ULL);
            assert(auditMock.lastEmailRfc.find("Date: Fri, 01 Jan 2027") != std::string::npos);
            draftsCount = 0;
            for (const auto& m : auditCore.db().listMessages()) {
                if (m.folder == "DRAFTS") ++draftsCount;
            }
            assert(draftsCount == 0); // Draft cleared once sent!

            // 8. Active voice recording blocks idle sleep AND Power Off cleanly stops active recording
            auditCore.osRuntime().navigateToRoute("voice_recorder");
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 4000ULL);
            auditCore.osTick(20000ULL); // > 10s screen timeout
            assert(auditCore.lifecycleState() == nokia::OsLifecycleState::READY);
            auditCore.osOnKey(NOKIA_KEY_END, true, 0, false, 20020ULL); // Power Options -> Power off (index 0)
            auditCore.osOnKey(NOKIA_KEY_SELECT, false, 0, false, 20040ULL);
            assert(auditMock.recStoppedOnPowerOff);
            assert(auditCore.lifecycleState() == nokia::OsLifecycleState::POWER_OFF);

            auditCore.shutdownCleanly();
            std::filesystem::remove(auditDb, aEc);
            std::filesystem::remove_all(auditRoot, aEc);
        }

        appCore.shutdownCleanly();
    }

    core.shutdownCleanly();
    std::cout << core.telemetrySummary() << '\n';
    return 0;
}
