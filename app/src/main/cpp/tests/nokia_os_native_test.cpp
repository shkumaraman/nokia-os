#include "../core/NokiaAccessibility.hpp"
#include "../core/NokiaClipboard.hpp"
#include "../core/NokiaDisplayEngine.hpp"
#include "../core/NokiaOsCore.hpp"
#include "../core/NokiaTextEditor.hpp"
#include "../hal/nokia_platform_services.h"

#include <cassert>
#include <cmath>
#include <cstdint>
#include <filesystem>
#include <iostream>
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
    float camZoom = 1.0f;
    NokiaCameraFilter camFilter = NOKIA_CAM_FILTER_NORMAL;
    NokiaCameraWhiteBalance camWb = NOKIA_CAM_WB_AUTO;
    bool camNight = false;
    bool camFlash = false;
    int32_t camPhotos = 0;
    int32_t camVideos = 0;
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
    return true;
}
bool vcamStopRec(void* ctx) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (st->camRec) st->camVideos++;
    st->camRec = false;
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

NokiaHalDevice makeVirtualHal(VirtualDisplayState& state, bool withCamera = false) {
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
        dev.camera.set_zoom = vcamZoom;
        dev.camera.switch_lens = vcamSwitch;
        dev.camera.set_filter = vcamFilter;
        dev.camera.set_white_balance = vcamWb;
        dev.camera.set_night_mode = vcamNight;
        dev.camera.set_flash = vcamFlash;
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

    // Accessibility config clamping & non-blocking announce/speak
    nokia::NokiaAccessibility a11y;
    NokiaA11yConfig raw{};
    raw.high_contrast_focus = true;
    raw.pointer_speed = 99.0f;
    raw.text_scale = 0.2f;
    raw.long_press_ms = 50;
    raw.key_repeat_ms = 900;
    a11y.setConfig(raw);
    const auto clamped = a11y.config();
    assert(clamped.high_contrast_focus);
    assert(std::fabs(clamped.pointer_speed - 3.0f) < 0.01f);
    assert(std::fabs(clamped.text_scale - 0.85f) < 0.01f);
    assert(clamped.long_press_ms == 250u);
    assert(clamped.key_repeat_ms == 300u);
    assert(a11y.announce("Focus moved") == NOKIA_SVC_UNSUPPORTED || a11y.announce("Focus moved") == NOKIA_SVC_OK);

    // Standby hardware key (DPAD_UP long-press) toggles torch via Nokia S40 OS Core + HAL
    assert(core.handleStandbyKey(NOKIA_KEY_UP, true));
    assert(core.isTorchOn());
    assert(core.handleStandbyKey(NOKIA_KEY_UP, true));
    assert(!core.isTorchOn());
    assert(!core.handleStandbyKey(NOKIA_KEY_UP, false));

    // Nokia S40 OS Mail / Gmail WebApp Service
    assert(core.mailMode() == NOKIA_MAIL_MODE_GMAIL_WEB);
    assert(core.mailInboxUrl() == "https://mail.google.com/");
    assert(core.mailAccountUrl() == "https://accounts.google.com/");
    const std::string cmUrl = core.mailComposeUrl("user@example.com", "Hello Nokia", "Line 1");
    assert(cmUrl == "https://mail.google.com/mail/?view=cm&fs=1&to=user%40example.com&su=Hello%20Nokia&body=Line%201");
    assert(core.isTrustedGmailUrl("https://mail.google.com/mail/u/0/#inbox"));
    assert(core.isTrustedGmailUrl("https://accounts.google.com/ServiceLogin"));
    assert(!core.isTrustedGmailUrl("http://mail.google.com/"));
    assert(!core.isTrustedGmailUrl("https://evil-mail.example.com/"));
    assert(!core.hasGoogleSessionCookie(""));
    assert(core.hasGoogleSessionCookie("NID=abc; SID=xyz123; HSID=qrs"));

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
    assert(camCore.cameraState().recording && camHw.camRec);
    assert(camCore.cameraStopRecording());
    assert(!camCore.cameraState().recording && camCore.cameraState().videosRecorded == 1U && camHw.camVideos == 1);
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

    // Delete custom folder recursively
    assert(core.fsDeleteEntry(nokia::NokiaStorageVolume::PHONE, "Work"));
    std::filesystem::remove_all(tmpPhone, ec);
    std::filesystem::remove_all(tmpSd, ec);

    std::cout << core.telemetrySummary() << '\n';
    return 0;
}
