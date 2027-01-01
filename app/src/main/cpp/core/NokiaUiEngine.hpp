#ifndef NOKIA_UI_ENGINE_HPP
#define NOKIA_UI_ENGINE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class NokiaUiScreenId : int32_t {
    STANDBY = 0,
    MAIN_MENU = 1,
    SETTINGS_HOME = 2,
    PROFILES_LIST = 3,
    TONES_SETTINGS = 4,
    DISPLAY_SETTINGS = 5,
    DATE_TIME_SETTINGS = 6,
    SHORTCUTS_SETTINGS = 7,
    CONNECTIVITY_SETTINGS = 8,
    LOCATION_SETTINGS = 9,
    CALL_SETTINGS = 10,
    DUAL_SIM_SETTINGS = 11,
    PHONE_SETTINGS = 12,
    LANGUAGE_PICKER = 13,
    ENHANCEMENTS_SETTINGS = 14,
    CONFIG_SETTINGS = 15,
    SECURITY_SETTINGS = 16,
    ACCESSIBILITY_SETTINGS = 17,
    EMERGENCY_ALERTS_SETTINGS = 18,
    PERMISSION_MANAGER = 19,
    SOFTWARE_UPDATE = 20,
    MEMORY_STATUS = 21,
    DEVICE_INFO = 22,
    RESTORE_FACTORY = 23,
    THEME_PICKER = 24,
    WALLPAPER_PICKER = 25,
    // Phase 2: Contacts, Messages, Call Register, Profiles
    CONTACTS_LIST = 26,
    CONTACT_DETAIL = 27,
    CONTACT_EDIT = 28,
    CONTACT_GROUPS = 29,
    SPEED_DIAL = 30,
    BUSINESS_CARD = 31,
    CONTACT_MEMORY = 32,
    MESSAGING_HOME = 33,
    MAIL_HOME = 34,
    EMAIL_SETTINGS = 35,
    MESSAGE_COMPOSE = 36,
    MESSAGE_SEND_TO = 37,
    MESSAGE_FOLDER = 38,
    MESSAGE_READ = 39,
    MESSAGE_TEMPLATES = 40,
    MESSAGE_SETTINGS = 41,
    SERVICE_COMMANDS = 42,
    INSTANT_MESSAGING = 43,
    VOICE_MAILBOX = 44,
    CALL_REGISTER_HOME = 45,
    CALL_LOG_LIST = 46,
    CALL_TIMERS = 47,
    DATA_COUNTERS = 48,
    MESSAGE_LOG = 49,
    POSITIONING_LOG = 50,
    PROFILE_EDIT = 51,
    // Phase 3: Top-level, remaining Settings, Gallery, Files, Media, Organiser, Apps/J2ME, Browser
    GO_TO_SHORTCUTS = 52,
    DIALER = 53,
    ACTIVE_CALL = 54,
    SIM_SERVICES = 55,
    TONE_PICKER = 56,
    BLUETOOTH_MANAGER = 57,
    WIFI_HOTSPOT = 58,
    CALL_DIVERT_SETTINGS = 59,
    CALL_BARRING_SETTINGS = 60,
    ACCESS_CODES_SETTINGS = 61,
    BOOT_SETTINGS = 62,
    EMERGENCY_ALERTS_HISTORY = 63,
    GALLERY_HOME = 64,
    GALLERY_FOLDER = 65,
    FILE_MANAGER_HOME = 66,
    FILE_MANAGER_FOLDER = 67,
    FILE_DETAIL = 68,
    IMAGE_EDITOR = 69,
    SLIDESHOW = 70,
    MEDIA_HOME = 71,
    CAMERA_APP = 72,
    VIDEO_RECORDER = 73,
    VIDEO_PLAYER = 74,
    MUSIC_PLAYER = 75,
    EQUALIZER_SETTINGS = 76,
    FM_RADIO = 77,
    VOICE_RECORDER = 78,
    ORGANISER_HOME = 79,
    ALARM_CLOCK = 80,
    CALENDAR_MONTH = 81,
    TO_DO_LIST = 82,
    NOTES_LIST = 83,
    NOTE_EDIT = 84,
    CALCULATOR = 85,
    COUNTDOWN_TIMER = 86,
    STOPWATCH = 87,
    APPLICATIONS_HOME = 88,
    APP_CATEGORY = 89,
    J2ME_RUNNER = 90,
    J2ME_INSTALLER = 91,
    J2ME_COMPAT_REPORT = 92,
    APP_PERMISSION_DETAIL = 93,
    PERMISSION_HISTORY = 94,
    WEB_HOME = 95,
    BROWSER_ADDRESS_BAR = 96,
    WEB_BROWSER_VIEW = 97,
    BOOKMARKS_LIST = 98,
    BROWSER_DOWNLOADS = 99,
    BROWSER_TABS = 100,
    BROWSER_PAGE_INFO = 101,
    BROWSER_SETTINGS = 102,
    BLUETOOTH_PAIRED = 103,
    BLUETOOTH_SEARCH = 104,
    WIFI_MANAGER = 105,
    WIFI_NETWORKS = 106,
    WORLD_CLOCK = 107,
    OTHER = 1000
};

// Matches Nokia/Android D-pad & softkey logical codes used across OS core
enum class NokiaUiKey : int32_t {
    NONE = 0,
    UP = 1,
    DOWN = 2,
    LEFT = 3,
    RIGHT = 4,
    SELECT = 5,
    SOFT_LEFT = 6,
    SOFT_RIGHT = 7,
    CALL = 8,
    END_POWER = 9
};

enum class NokiaUiActionType : int32_t {
    NONE = 0,
    SELECTION_CHANGED = 1,
    OPEN_MAIN_MENU = 2,
    NAVIGATE_SETTINGS_ITEM = 3,
    ACTIVATE = 4,
    POP_BACK = 5,
    GO_STANDBY = 6,
    // Phase 2: Overlays & core app hubs
    DISMISS_OVERLAY = 7,
    CONFIRM_DIALOG = 8,
    SELECT_CONTEXT_OPTION = 9,
    NAVIGATE_MESSAGING_ITEM = 10,
    NAVIGATE_CALL_REGISTER_ITEM = 11,
    ACTIVATE_PROFILE = 12,
    // Phase 3: Media, Organiser, Browser & Shortcuts hubs
    NAVIGATE_MEDIA_ITEM = 13,
    NAVIGATE_ORGANISER_ITEM = 14,
    NAVIGATE_WEB_ITEM = 15,
    ACTIVATE_SHORTCUT = 16
};

enum class NokiaUiOverlayType : int32_t {
    NONE = 0,
    CONTEXT_MENU = 1,
    DIALOG = 2
};

struct NokiaUiSoftkeys {
    std::string left;
    std::string center;
    std::string right;
};

struct NokiaUiFrame {
    std::string routeKey;
    NokiaUiScreenId screenId = NokiaUiScreenId::OTHER;
    std::string title;
    std::string leftSoft;
    std::string centerSoft;
    std::string rightSoft;
    int32_t selectedIndex = 0;
    int32_t itemCount = 0;
};

struct NokiaUiActionResult {
    NokiaUiActionType type = NokiaUiActionType::NONE;
    int32_t selectedIndex = 0;
    std::string targetRoute;
};

/**
 * Pure C++20 Nokia Series 40 UI Navigation & State Engine (Phase 1 + Phase 2 + Phase 3).
 * Owns the canonical OS screen backstack, per-screen selection history,
 * 3-column grid cursor math, Dialog & Options/Context menu overlay state,
 * Main Menu / Settings / Messaging / Call Register / Profiles / Media / Organiser /
 * Browser / GoTo Shortcuts route tables, and softkey/key action resolution
 * with zero Android/JNI/Compose dependencies.
 */
class NokiaUiEngine {
public:
    NokiaUiEngine();

    void resetToStandby();
    void pushScreen(
        const std::string& routeKey,
        const std::string& title = "",
        const std::string& leftSoft = "",
        const std::string& centerSoft = "",
        const std::string& rightSoft = "Back",
        int32_t itemCount = 0,
        int32_t initialIndex = 0
    );
    void replaceTop(
        const std::string& routeKey,
        const std::string& title = "",
        const std::string& leftSoft = "",
        const std::string& centerSoft = "",
        const std::string& rightSoft = "Back",
        int32_t itemCount = 0,
        int32_t initialIndex = 0
    );
    bool popBack();
    void popToStandby();

    void setSelectedIndex(int32_t index);
    void setItemCount(int32_t count);
    void setMainMenuGridMode(bool isGrid) noexcept { mainMenuIsGrid_ = isGrid; }
    [[nodiscard]] bool isMainMenuGridMode() const noexcept { return mainMenuIsGrid_; }

    // Phase 2: Overlay state (Options/Context Menu & Dialog)
    void openContextMenu(int32_t itemCount, int32_t initialIndex = 0);
    void closeContextMenu();
    void openDialog(bool isConfirm, bool confirmOnRight, const std::string& title = "");
    void closeDialog();
    [[nodiscard]] NokiaUiOverlayType activeOverlay() const noexcept { return overlayType_; }
    [[nodiscard]] int32_t contextMenuIndex() const noexcept { return contextMenuIndex_; }
    [[nodiscard]] int32_t contextMenuCount() const noexcept { return contextMenuCount_; }
    [[nodiscard]] bool isDialogConfirmOnRight() const noexcept { return dialogConfirmOnRight_; }
    [[nodiscard]] std::string dialogTitle() const { return dialogTitle_; }

    [[nodiscard]] int32_t moveSelection(int32_t delta, int32_t itemCount, bool wrap = true);
    [[nodiscard]] static int32_t moveGrid3(int32_t currentIdx, int32_t size, NokiaUiKey key) noexcept;

    [[nodiscard]] NokiaUiActionResult handleKey(NokiaUiKey key, int32_t itemCount);
    [[nodiscard]] NokiaUiActionResult handleOverlayKey(NokiaUiKey key);

    [[nodiscard]] std::string currentRoute() const;
    [[nodiscard]] NokiaUiScreenId currentScreenId() const noexcept;
    [[nodiscard]] std::string currentTitle() const;
    [[nodiscard]] int32_t currentSelectedIndex() const noexcept;
    [[nodiscard]] int32_t currentItemCount() const noexcept;
    [[nodiscard]] int32_t backstackDepth() const noexcept;
    [[nodiscard]] NokiaUiSoftkeys currentSoftkeys() const;
    [[nodiscard]] std::vector<std::string> backstackRoutes() const;

    // Canonical OS route tables & helpers (Phase 1 + Phase 2 + Phase 3)
    [[nodiscard]] static NokiaUiScreenId classifyRoute(const std::string& routeKey);
    [[nodiscard]] static int32_t mainMenuItemCount() noexcept { return 20; }
    [[nodiscard]] static std::string mainMenuRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t settingsHomeItemCount() noexcept { return 19; }
    [[nodiscard]] static std::string settingsHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t messagingHomeItemCount() noexcept { return 15; }
    [[nodiscard]] static std::string messagingHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t callRegisterHomeItemCount() noexcept { return 7; }
    [[nodiscard]] static std::string callRegisterHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t profilesItemCount() noexcept { return 6; }
    [[nodiscard]] static std::string profileIdForIndex(int32_t index);
    [[nodiscard]] static int32_t mediaHomeItemCount() noexcept { return 6; }
    [[nodiscard]] static std::string mediaHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t organiserHomeItemCount() noexcept { return 6; }
    [[nodiscard]] static std::string organiserHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t webHomeItemCount() noexcept { return 8; }
    [[nodiscard]] static std::string webHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t shortcutsItemCount() noexcept { return 12; }
    [[nodiscard]] static std::string shortcutIdForIndex(int32_t index);
    [[nodiscard]] static NokiaUiSoftkeys defaultSoftkeysFor(NokiaUiScreenId screenId);

    [[nodiscard]] std::string statusSummary() const;

private:
    std::vector<NokiaUiFrame> backstack_;
    bool mainMenuIsGrid_ = true;
    NokiaUiOverlayType overlayType_ = NokiaUiOverlayType::NONE;
    int32_t contextMenuIndex_ = 0;
    int32_t contextMenuCount_ = 0;
    bool dialogIsConfirm_ = false;
    bool dialogConfirmOnRight_ = false;
    std::string dialogTitle_;
};

} // namespace nokia

#endif // NOKIA_UI_ENGINE_HPP
