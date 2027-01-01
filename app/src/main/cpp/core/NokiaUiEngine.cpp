#include "NokiaUiEngine.hpp"

#include <algorithm>
#include <sstream>

namespace nokia {

namespace {

constexpr const char* kStandbyRoute = "standby";
constexpr const char* kMainMenuRoute = "main_menu";
constexpr const char* kSettingsHomeRoute = "settings_home";

// Matches StandbyAndMenuScreens.kt buildMainMenuItems() order (19 base + optional SIM services)
constexpr int32_t kDefaultMainMenuVisibleCount = 19;
constexpr const char* kMainMenuRoutes[20] = {
    "messaging_home",
    "mail_home",
    "contacts_list",
    "call_register_home",
    "gallery_home",
    "file_manager",
    "media_home",
    "organiser_home",
    "calendar_month",
    "calculator",
    "applications_home",
    "alarm_clock",
    "camera_app",
    "web_home",
    "settings_home",
    "music_player",
    "fm_radio",
    "voice_recorder",
    "notes_list",
    "sim_services"
};

// Matches SettingsHome order (19 items; SW update lives directly inside Device info)
constexpr const char* kSettingsHomeRoutes[19] = {
    "profiles_list",
    "tones_settings",
    "display_settings",
    "date_time_settings",
    "shortcuts_settings",
    "connectivity_settings",
    "location_settings",
    "call_settings",
    "dual_sim_settings",
    "phone_settings",
    "enhancements_settings",
    "config_settings",
    "security_settings",
    "accessibility_settings",
    "emergency_alerts_settings",
    "permission_manager",
    "memory_status",
    "device_info",
    "restore_factory"
};

// Matches S40DisplayHost.kt MessagingHome dispatch order (15 items)
constexpr const char* kMessagingHomeRoutes[15] = {
    "message_compose_sms",
    "message_folder_inbox",
    "message_folder_sent",
    "message_folder_drafts",
    "message_folder_outbox",
    "message_folder_saved",
    "message_compose_mms",
    "message_compose_audio",
    "mail_home",
    "message_compose_flash",
    "instant_messaging",
    "voice_mailbox",
    "message_templates",
    "service_commands",
    "message_settings"
};

// Matches S40DisplayHost.kt CallRegisterHome dispatch order (7 items)
constexpr const char* kCallRegisterHomeRoutes[7] = {
    "call_log_missed",
    "call_log_received",
    "call_log_dialled",
    "call_timers",
    "data_counters",
    "message_log",
    "positioning_log"
};

// Matches PhoneModels.kt S40ProfileId.entries order (6 profiles)
constexpr const char* kProfileIds[6] = {
    "general",
    "silent",
    "vibration",
    "meeting",
    "outdoor",
    "pager"
};

// Matches S40DisplayHost.kt MediaHome dispatch order (6 items)
constexpr const char* kMediaHomeRoutes[6] = {
    "camera_app",
    "video_recorder",
    "music_player",
    "equalizer_settings",
    "fm_radio",
    "voice_recorder"
};

// Matches S40DisplayHost.kt OrganiserHome dispatch order (6 items)
constexpr const char* kOrganiserHomeRoutes[6] = {
    "to_do_list",
    "notes_list",
    "world_clock",
    "countdown_timer",
    "stopwatch",
    "toggle_flashlight"
};

// Matches S40DisplayHost.kt WebHome dispatch order (8 items)
constexpr const char* kWebHomeRoutes[8] = {
    "browser_address_bar",
    "web_browser_view",
    "bookmarks_list",
    "browser_history",
    "browser_downloads",
    "browser_tabs",
    "browser_settings",
    "clear_browsing_data"
};

// Matches S40DisplayHost.kt GoToShortcuts dispatch order (12 items)
constexpr const char* kShortcutIds[12] = {
    "create_sms",
    "contacts",
    "alarms",
    "calculator",
    "camera",
    "music",
    "radio",
    "notes",
    "bluetooth",
    "profiles",
    "browser",
    "flashlight"
};

} // namespace

NokiaUiEngine::NokiaUiEngine() {
    resetToStandby();
}

void NokiaUiEngine::resetToStandby() {
    backstack_.clear();
    overlayType_ = NokiaUiOverlayType::NONE;
    contextMenuIndex_ = 0;
    contextMenuCount_ = 0;
    dialogIsConfirm_ = false;
    dialogConfirmOnRight_ = false;
    dialogTitle_.clear();

    NokiaUiFrame root;
    root.routeKey = kStandbyRoute;
    root.screenId = NokiaUiScreenId::STANDBY;
    root.title = "Standby";
    root.leftSoft = "Go to";
    root.centerSoft = "Menu";
    root.rightSoft = "Names";
    root.selectedIndex = 0;
    root.itemCount = 0;
    backstack_.push_back(std::move(root));
}

void NokiaUiEngine::pushScreen(
    const std::string& routeKey,
    const std::string& title,
    const std::string& leftSoft,
    const std::string& centerSoft,
    const std::string& rightSoft,
    int32_t itemCount,
    int32_t initialIndex
) {
    closeContextMenu();
    const std::string safeRoute = routeKey.empty() ? "unknown" : routeKey;
    const NokiaUiScreenId screenId = classifyRoute(safeRoute);
    const NokiaUiSoftkeys defaults = defaultSoftkeysFor(screenId);

    NokiaUiFrame frame;
    frame.routeKey = safeRoute;
    frame.screenId = screenId;
    frame.title = title;
    frame.leftSoft = leftSoft.empty() ? defaults.left : leftSoft;
    frame.centerSoft = centerSoft.empty() ? defaults.center : centerSoft;
    frame.rightSoft = rightSoft.empty() ? defaults.right : rightSoft;
    frame.itemCount = std::max<int32_t>(0, itemCount);
    if (frame.itemCount > 0) {
        frame.selectedIndex = std::clamp(initialIndex, 0, frame.itemCount - 1);
    } else {
        frame.selectedIndex = std::max<int32_t>(0, initialIndex);
    }
    backstack_.push_back(std::move(frame));
}

void NokiaUiEngine::replaceTop(
    const std::string& routeKey,
    const std::string& title,
    const std::string& leftSoft,
    const std::string& centerSoft,
    const std::string& rightSoft,
    int32_t itemCount,
    int32_t initialIndex
) {
    if (!backstack_.empty()) {
        backstack_.pop_back();
    }
    pushScreen(routeKey, title, leftSoft, centerSoft, rightSoft, itemCount, initialIndex);
}

bool NokiaUiEngine::popBack() {
    if (backstack_.size() <= 1) {
        return false;
    }
    closeContextMenu();
    backstack_.pop_back();
    return true;
}

void NokiaUiEngine::popToStandby() {
    resetToStandby();
}

void NokiaUiEngine::setSelectedIndex(int32_t index) {
    if (backstack_.empty()) resetToStandby();
    auto& top = backstack_.back();
    if (top.itemCount > 0) {
        top.selectedIndex = std::clamp(index, 0, top.itemCount - 1);
    } else {
        top.selectedIndex = std::max<int32_t>(0, index);
    }
}

void NokiaUiEngine::setItemCount(int32_t count) {
    if (backstack_.empty()) resetToStandby();
    auto& top = backstack_.back();
    top.itemCount = std::max<int32_t>(0, count);
    if (top.itemCount > 0 && top.selectedIndex >= top.itemCount) {
        top.selectedIndex = top.itemCount - 1;
    }
}

void NokiaUiEngine::openContextMenu(int32_t itemCount, int32_t initialIndex) {
    if (itemCount <= 0) {
        closeContextMenu();
        return;
    }
    overlayType_ = NokiaUiOverlayType::CONTEXT_MENU;
    contextMenuCount_ = itemCount;
    contextMenuIndex_ = std::clamp(initialIndex, 0, itemCount - 1);
}

void NokiaUiEngine::closeContextMenu() {
    if (overlayType_ == NokiaUiOverlayType::CONTEXT_MENU) {
        overlayType_ = NokiaUiOverlayType::NONE;
    }
    contextMenuIndex_ = 0;
    contextMenuCount_ = 0;
}

void NokiaUiEngine::openDialog(bool isConfirm, bool confirmOnRight, const std::string& title) {
    overlayType_ = NokiaUiOverlayType::DIALOG;
    contextMenuIndex_ = 0;
    contextMenuCount_ = 0;
    dialogIsConfirm_ = isConfirm;
    dialogConfirmOnRight_ = confirmOnRight;
    dialogTitle_ = title;
}

void NokiaUiEngine::closeDialog() {
    if (overlayType_ == NokiaUiOverlayType::DIALOG) {
        overlayType_ = NokiaUiOverlayType::NONE;
    }
    dialogIsConfirm_ = false;
    dialogConfirmOnRight_ = false;
    dialogTitle_.clear();
}

int32_t NokiaUiEngine::moveSelection(int32_t delta, int32_t itemCount, bool wrap) {
    if (backstack_.empty()) resetToStandby();
    auto& top = backstack_.back();
    const int32_t count = (itemCount > 0) ? itemCount : top.itemCount;
    if (count <= 0) {
        top.selectedIndex = 0;
        return 0;
    }
    top.itemCount = count;
    const int32_t cur = std::clamp(top.selectedIndex, 0, count - 1);
    int32_t next = cur + delta;
    if (wrap) {
        next = ((next % count) + count) % count;
    } else {
        next = std::clamp(next, 0, count - 1);
    }
    top.selectedIndex = next;
    return next;
}

int32_t NokiaUiEngine::moveGrid3(int32_t currentIdx, int32_t size, NokiaUiKey key) noexcept {
    if (size <= 0) return 0;
    const int32_t cur = std::clamp(currentIdx, 0, size - 1);
    constexpr int32_t kCols = 3;
    const int32_t lastRowStart = ((size - 1) / kCols) * kCols;
    switch (key) {
        case NokiaUiKey::LEFT:
            return (cur > 0) ? (cur - 1) : (size - 1);
        case NokiaUiKey::RIGHT:
            return (cur < size - 1) ? (cur + 1) : 0;
        case NokiaUiKey::UP:
            if (cur - kCols >= 0) {
                return cur - kCols;
            } else {
                const int32_t col = cur % kCols;
                const int32_t target = lastRowStart + col;
                return (target < size) ? target : std::max<int32_t>(0, lastRowStart - kCols + col);
            }
        case NokiaUiKey::DOWN:
            if (cur + kCols < size) {
                return cur + kCols;
            } else if ((cur / kCols) < (lastRowStart / kCols)) {
                return size - 1;
            } else {
                return cur % kCols;
            }
        default:
            return cur;
    }
}

NokiaUiActionResult NokiaUiEngine::handleOverlayKey(NokiaUiKey key) {
    NokiaUiActionResult res;
    if (overlayType_ == NokiaUiOverlayType::DIALOG) {
        if (key == NokiaUiKey::END_POWER) {
            closeDialog();
            res.type = NokiaUiActionType::DISMISS_OVERLAY;
            res.targetRoute = "dialog";
            return res;
        }
        if (dialogConfirmOnRight_) {
            if (key == NokiaUiKey::SOFT_LEFT) {
                closeDialog();
                res.type = NokiaUiActionType::DISMISS_OVERLAY;
                res.targetRoute = "dialog";
            } else if (key == NokiaUiKey::SOFT_RIGHT || key == NokiaUiKey::SELECT) {
                closeDialog();
                res.type = NokiaUiActionType::CONFIRM_DIALOG;
                res.targetRoute = "dialog";
            }
        } else {
            if (key == NokiaUiKey::SELECT) {
                closeDialog();
                res.type = NokiaUiActionType::CONFIRM_DIALOG;
                res.targetRoute = "dialog";
            } else if (key == NokiaUiKey::SOFT_RIGHT) {
                closeDialog();
                res.type = NokiaUiActionType::DISMISS_OVERLAY;
                res.targetRoute = "dialog";
            }
        }
        return res;
    }

    if (overlayType_ == NokiaUiOverlayType::CONTEXT_MENU) {
        if (contextMenuCount_ <= 0) {
            closeContextMenu();
            res.type = NokiaUiActionType::DISMISS_OVERLAY;
            res.targetRoute = "context_menu";
            return res;
        }
        switch (key) {
            case NokiaUiKey::UP:
                contextMenuIndex_ = (contextMenuIndex_ - 1 + contextMenuCount_) % contextMenuCount_;
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = contextMenuIndex_;
                res.targetRoute = "context_menu";
                return res;
            case NokiaUiKey::DOWN:
                contextMenuIndex_ = (contextMenuIndex_ + 1) % contextMenuCount_;
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = contextMenuIndex_;
                res.targetRoute = "context_menu";
                return res;
            case NokiaUiKey::SELECT:
            case NokiaUiKey::SOFT_LEFT: {
                const int32_t chosen = std::clamp(contextMenuIndex_, 0, contextMenuCount_ - 1);
                closeContextMenu();
                res.type = NokiaUiActionType::SELECT_CONTEXT_OPTION;
                res.selectedIndex = chosen;
                res.targetRoute = "context_menu";
                return res;
            }
            case NokiaUiKey::SOFT_RIGHT:
                closeContextMenu();
                res.type = NokiaUiActionType::DISMISS_OVERLAY;
                res.targetRoute = "context_menu";
                return res;
            case NokiaUiKey::END_POWER:
                popToStandby();
                res.type = NokiaUiActionType::GO_STANDBY;
                res.selectedIndex = 0;
                res.targetRoute = kStandbyRoute;
                return res;
            default:
                res.selectedIndex = contextMenuIndex_;
                return res;
        }
    }

    return res;
}

NokiaUiActionResult NokiaUiEngine::handleKey(NokiaUiKey key, int32_t itemCount) {
    if (overlayType_ != NokiaUiOverlayType::NONE) {
        return handleOverlayKey(key);
    }

    if (backstack_.empty()) resetToStandby();
    auto& top = backstack_.back();
    if (itemCount > 0) {
        top.itemCount = itemCount;
    }
    NokiaUiActionResult res;
    res.selectedIndex = top.selectedIndex;

    if (key == NokiaUiKey::END_POWER && top.screenId != NokiaUiScreenId::STANDBY) {
        popToStandby();
        res.type = NokiaUiActionType::GO_STANDBY;
        res.selectedIndex = 0;
        res.targetRoute = kStandbyRoute;
        return res;
    }

    switch (top.screenId) {
        case NokiaUiScreenId::STANDBY:
            if (key == NokiaUiKey::SELECT) {
                res.type = NokiaUiActionType::OPEN_MAIN_MENU;
                res.targetRoute = kMainMenuRoute;
            } else if (key == NokiaUiKey::SOFT_LEFT || key == NokiaUiKey::SOFT_RIGHT) {
                res.type = NokiaUiActionType::ACTIVATE;
            }
            return res;

        case NokiaUiScreenId::MAIN_MENU: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : kDefaultMainMenuVisibleCount;
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP || key == NokiaUiKey::DOWN ||
                key == NokiaUiKey::LEFT || key == NokiaUiKey::RIGHT) {
                int32_t nextIdx = top.selectedIndex;
                if (mainMenuIsGrid_) {
                    nextIdx = moveGrid3(top.selectedIndex, count, key);
                    top.selectedIndex = nextIdx;
                } else if (key == NokiaUiKey::UP || key == NokiaUiKey::LEFT) {
                    nextIdx = moveSelection(-1, count, true);
                } else {
                    nextIdx = moveSelection(1, count, true);
                }
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = nextIdx;
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::ACTIVATE;
                res.selectedIndex = top.selectedIndex;
                res.targetRoute = mainMenuRouteForIndex(top.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::SETTINGS_HOME: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : settingsHomeItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::NAVIGATE_SETTINGS_ITEM;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, settingsHomeItemCount() - 1);
                res.targetRoute = settingsHomeRouteForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::MESSAGING_HOME: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : messagingHomeItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::NAVIGATE_MESSAGING_ITEM;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, messagingHomeItemCount() - 1);
                res.targetRoute = messagingHomeRouteForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::CALL_REGISTER_HOME: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : callRegisterHomeItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::NAVIGATE_CALL_REGISTER_ITEM;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, callRegisterHomeItemCount() - 1);
                res.targetRoute = callRegisterHomeRouteForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::PROFILES_LIST: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : profilesItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::ACTIVATE_PROFILE;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, profilesItemCount() - 1);
                res.targetRoute = profileIdForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::MEDIA_HOME: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : mediaHomeItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::NAVIGATE_MEDIA_ITEM;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, mediaHomeItemCount() - 1);
                res.targetRoute = mediaHomeRouteForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::ORGANISER_HOME: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : organiserHomeItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::NAVIGATE_ORGANISER_ITEM;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, organiserHomeItemCount() - 1);
                res.targetRoute = organiserHomeRouteForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::WEB_HOME: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : webHomeItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::NAVIGATE_WEB_ITEM;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, webHomeItemCount() - 1);
                res.targetRoute = webHomeRouteForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        case NokiaUiScreenId::GO_TO_SHORTCUTS: {
            const int32_t count = (top.itemCount > 0) ? top.itemCount : shortcutsItemCount();
            if (key == NokiaUiKey::SOFT_RIGHT) {
                popBack();
                res.type = NokiaUiActionType::POP_BACK;
                res.selectedIndex = currentSelectedIndex();
                res.targetRoute = currentRoute();
                return res;
            }
            if (key == NokiaUiKey::UP) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, count, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, count, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::ACTIVATE_SHORTCUT;
                res.selectedIndex = std::clamp(top.selectedIndex, 0, shortcutsItemCount() - 1);
                res.targetRoute = shortcutIdForIndex(res.selectedIndex);
                return res;
            }
            return res;
        }

        default: {
            if (key == NokiaUiKey::SOFT_RIGHT) {
                if (popBack()) {
                    res.type = NokiaUiActionType::POP_BACK;
                    res.selectedIndex = currentSelectedIndex();
                    res.targetRoute = currentRoute();
                }
                return res;
            }
            if (key == NokiaUiKey::UP && top.itemCount > 0) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(-1, top.itemCount, true);
                return res;
            }
            if (key == NokiaUiKey::DOWN && top.itemCount > 0) {
                res.type = NokiaUiActionType::SELECTION_CHANGED;
                res.selectedIndex = moveSelection(1, top.itemCount, true);
                return res;
            }
            if (key == NokiaUiKey::SELECT || key == NokiaUiKey::SOFT_LEFT) {
                res.type = NokiaUiActionType::ACTIVATE;
                res.selectedIndex = top.selectedIndex;
                return res;
            }
            return res;
        }
    }
}

std::string NokiaUiEngine::currentRoute() const {
    return backstack_.empty() ? kStandbyRoute : backstack_.back().routeKey;
}

NokiaUiScreenId NokiaUiEngine::currentScreenId() const noexcept {
    return backstack_.empty() ? NokiaUiScreenId::STANDBY : backstack_.back().screenId;
}

std::string NokiaUiEngine::currentTitle() const {
    return backstack_.empty() ? "Standby" : backstack_.back().title;
}

int32_t NokiaUiEngine::currentSelectedIndex() const noexcept {
    return backstack_.empty() ? 0 : backstack_.back().selectedIndex;
}

int32_t NokiaUiEngine::currentItemCount() const noexcept {
    return backstack_.empty() ? 0 : backstack_.back().itemCount;
}

int32_t NokiaUiEngine::backstackDepth() const noexcept {
    return static_cast<int32_t>(backstack_.size());
}

NokiaUiSoftkeys NokiaUiEngine::currentSoftkeys() const {
    if (overlayType_ == NokiaUiOverlayType::DIALOG) {
        if (dialogConfirmOnRight_) {
            return {"Cancel", dialogIsConfirm_ ? "OK" : "", "OK"};
        }
        return {"", dialogIsConfirm_ ? "Yes" : "OK", "Cancel"};
    }
    if (overlayType_ == NokiaUiOverlayType::CONTEXT_MENU) {
        return {"Select", "Select", "Back"};
    }
    if (backstack_.empty()) {
        return defaultSoftkeysFor(NokiaUiScreenId::STANDBY);
    }
    const auto& top = backstack_.back();
    return {top.leftSoft, top.centerSoft, top.rightSoft};
}

std::vector<std::string> NokiaUiEngine::backstackRoutes() const {
    std::vector<std::string> out;
    out.reserve(backstack_.size());
    for (const auto& f : backstack_) {
        out.push_back(f.routeKey);
    }
    return out;
}

NokiaUiScreenId NokiaUiEngine::classifyRoute(const std::string& routeKey) {
    if (routeKey == kStandbyRoute) return NokiaUiScreenId::STANDBY;
    if (routeKey == kMainMenuRoute) return NokiaUiScreenId::MAIN_MENU;
    if (routeKey == kSettingsHomeRoute) return NokiaUiScreenId::SETTINGS_HOME;
    if (routeKey == "profiles_list") return NokiaUiScreenId::PROFILES_LIST;
    if (routeKey == "profile_edit") return NokiaUiScreenId::PROFILE_EDIT;
    if (routeKey == "tones_settings") return NokiaUiScreenId::TONES_SETTINGS;
    if (routeKey == "display_settings") return NokiaUiScreenId::DISPLAY_SETTINGS;
    if (routeKey == "date_time_settings") return NokiaUiScreenId::DATE_TIME_SETTINGS;
    if (routeKey == "shortcuts_settings") return NokiaUiScreenId::SHORTCUTS_SETTINGS;
    if (routeKey == "connectivity_settings") return NokiaUiScreenId::CONNECTIVITY_SETTINGS;
    if (routeKey == "location_settings") return NokiaUiScreenId::LOCATION_SETTINGS;
    if (routeKey == "call_settings") return NokiaUiScreenId::CALL_SETTINGS;
    if (routeKey == "dual_sim_settings") return NokiaUiScreenId::DUAL_SIM_SETTINGS;
    if (routeKey == "phone_settings") return NokiaUiScreenId::PHONE_SETTINGS;
    if (routeKey == "language_picker") return NokiaUiScreenId::LANGUAGE_PICKER;
    if (routeKey == "enhancements_settings") return NokiaUiScreenId::ENHANCEMENTS_SETTINGS;
    if (routeKey == "config_settings") return NokiaUiScreenId::CONFIG_SETTINGS;
    if (routeKey == "security_settings") return NokiaUiScreenId::SECURITY_SETTINGS;
    if (routeKey == "accessibility_settings") return NokiaUiScreenId::ACCESSIBILITY_SETTINGS;
    if (routeKey == "emergency_alerts_settings") return NokiaUiScreenId::EMERGENCY_ALERTS_SETTINGS;
    if (routeKey == "permission_manager") return NokiaUiScreenId::PERMISSION_MANAGER;
    if (routeKey == "software_update") return NokiaUiScreenId::SOFTWARE_UPDATE;
    if (routeKey == "memory_status") return NokiaUiScreenId::MEMORY_STATUS;
    if (routeKey == "device_info") return NokiaUiScreenId::DEVICE_INFO;
    if (routeKey == "restore_factory") return NokiaUiScreenId::RESTORE_FACTORY;
    if (routeKey == "theme_picker") return NokiaUiScreenId::THEME_PICKER;
    if (routeKey == "wallpaper_picker") return NokiaUiScreenId::WALLPAPER_PICKER;
    // Phase 2: Contacts
    if (routeKey == "contacts_list") return NokiaUiScreenId::CONTACTS_LIST;
    if (routeKey == "contact_detail") return NokiaUiScreenId::CONTACT_DETAIL;
    if (routeKey == "contact_edit") return NokiaUiScreenId::CONTACT_EDIT;
    if (routeKey == "contact_groups") return NokiaUiScreenId::CONTACT_GROUPS;
    if (routeKey == "speed_dial") return NokiaUiScreenId::SPEED_DIAL;
    if (routeKey == "business_card") return NokiaUiScreenId::BUSINESS_CARD;
    if (routeKey == "contact_memory") return NokiaUiScreenId::CONTACT_MEMORY;
    // Phase 2: Messages
    if (routeKey == "messaging_home") return NokiaUiScreenId::MESSAGING_HOME;
    if (routeKey == "mail_home") return NokiaUiScreenId::MAIL_HOME;
    if (routeKey == "email_settings") return NokiaUiScreenId::EMAIL_SETTINGS;
    if (routeKey == "message_compose") return NokiaUiScreenId::MESSAGE_COMPOSE;
    if (routeKey == "message_send_to") return NokiaUiScreenId::MESSAGE_SEND_TO;
    if (routeKey == "message_folder") return NokiaUiScreenId::MESSAGE_FOLDER;
    if (routeKey == "message_read") return NokiaUiScreenId::MESSAGE_READ;
    if (routeKey == "message_templates") return NokiaUiScreenId::MESSAGE_TEMPLATES;
    if (routeKey == "message_settings") return NokiaUiScreenId::MESSAGE_SETTINGS;
    if (routeKey == "service_commands") return NokiaUiScreenId::SERVICE_COMMANDS;
    if (routeKey == "instant_messaging") return NokiaUiScreenId::INSTANT_MESSAGING;
    if (routeKey == "voice_mailbox") return NokiaUiScreenId::VOICE_MAILBOX;
    // Phase 2: Call Register
    if (routeKey == "call_register_home") return NokiaUiScreenId::CALL_REGISTER_HOME;
    if (routeKey == "call_log_list") return NokiaUiScreenId::CALL_LOG_LIST;
    if (routeKey == "call_timers") return NokiaUiScreenId::CALL_TIMERS;
    if (routeKey == "data_counters") return NokiaUiScreenId::DATA_COUNTERS;
    if (routeKey == "message_log") return NokiaUiScreenId::MESSAGE_LOG;
    if (routeKey == "positioning_log") return NokiaUiScreenId::POSITIONING_LOG;
    // Phase 3: Top-level & remaining Settings
    if (routeKey == "go_to_shortcuts") return NokiaUiScreenId::GO_TO_SHORTCUTS;
    if (routeKey == "dialer") return NokiaUiScreenId::DIALER;
    if (routeKey == "active_call") return NokiaUiScreenId::ACTIVE_CALL;
    if (routeKey == "sim_services") return NokiaUiScreenId::SIM_SERVICES;
    if (routeKey == "tone_picker") return NokiaUiScreenId::TONE_PICKER;
    if (routeKey == "bluetooth_manager") return NokiaUiScreenId::BLUETOOTH_MANAGER;
    if (routeKey == "bluetooth_paired") return NokiaUiScreenId::BLUETOOTH_PAIRED;
    if (routeKey == "bluetooth_search") return NokiaUiScreenId::BLUETOOTH_SEARCH;
    if (routeKey == "wifi_hotspot") return NokiaUiScreenId::WIFI_HOTSPOT;
    if (routeKey == "wifi_manager") return NokiaUiScreenId::WIFI_MANAGER;
    if (routeKey == "wifi_networks") return NokiaUiScreenId::WIFI_NETWORKS;
    if (routeKey == "call_divert_settings") return NokiaUiScreenId::CALL_DIVERT_SETTINGS;
    if (routeKey == "call_barring_settings") return NokiaUiScreenId::CALL_BARRING_SETTINGS;
    if (routeKey == "access_codes_settings") return NokiaUiScreenId::ACCESS_CODES_SETTINGS;
    if (routeKey == "boot_settings") return NokiaUiScreenId::BOOT_SETTINGS;
    if (routeKey == "emergency_alerts_history") return NokiaUiScreenId::EMERGENCY_ALERTS_HISTORY;
    // Phase 3: Gallery & File Manager
    if (routeKey == "gallery_home") return NokiaUiScreenId::GALLERY_HOME;
    if (routeKey == "gallery_folder") return NokiaUiScreenId::GALLERY_FOLDER;
    if (routeKey == "file_manager") return NokiaUiScreenId::FILE_MANAGER_HOME;
    if (routeKey == "file_manager_folder") return NokiaUiScreenId::FILE_MANAGER_FOLDER;
    if (routeKey == "file_detail") return NokiaUiScreenId::FILE_DETAIL;
    if (routeKey == "image_editor") return NokiaUiScreenId::IMAGE_EDITOR;
    if (routeKey == "slideshow") return NokiaUiScreenId::SLIDESHOW;
    // Phase 3: Media
    if (routeKey == "media_home") return NokiaUiScreenId::MEDIA_HOME;
    if (routeKey == "camera_app") return NokiaUiScreenId::CAMERA_APP;
    if (routeKey == "video_recorder") return NokiaUiScreenId::VIDEO_RECORDER;
    if (routeKey == "video_player") return NokiaUiScreenId::VIDEO_PLAYER;
    if (routeKey == "music_player") return NokiaUiScreenId::MUSIC_PLAYER;
    if (routeKey == "equalizer_settings") return NokiaUiScreenId::EQUALIZER_SETTINGS;
    if (routeKey == "fm_radio") return NokiaUiScreenId::FM_RADIO;
    if (routeKey == "voice_recorder") return NokiaUiScreenId::VOICE_RECORDER;
    // Phase 3: Organiser
    if (routeKey == "organiser_home") return NokiaUiScreenId::ORGANISER_HOME;
    if (routeKey == "alarm_clock") return NokiaUiScreenId::ALARM_CLOCK;
    if (routeKey == "calendar_month") return NokiaUiScreenId::CALENDAR_MONTH;
    if (routeKey == "to_do_list") return NokiaUiScreenId::TO_DO_LIST;
    if (routeKey == "notes_list") return NokiaUiScreenId::NOTES_LIST;
    if (routeKey == "note_edit") return NokiaUiScreenId::NOTE_EDIT;
    if (routeKey == "calculator") return NokiaUiScreenId::CALCULATOR;
    if (routeKey == "countdown_timer") return NokiaUiScreenId::COUNTDOWN_TIMER;
    if (routeKey == "stopwatch") return NokiaUiScreenId::STOPWATCH;
    if (routeKey == "world_clock") return NokiaUiScreenId::WORLD_CLOCK;
    // Phase 3: Applications & J2ME
    if (routeKey == "applications_home") return NokiaUiScreenId::APPLICATIONS_HOME;
    if (routeKey == "app_category") return NokiaUiScreenId::APP_CATEGORY;
    if (routeKey == "j2me_runner") return NokiaUiScreenId::J2ME_RUNNER;
    if (routeKey == "j2me_installer") return NokiaUiScreenId::J2ME_INSTALLER;
    if (routeKey == "j2me_compat_report") return NokiaUiScreenId::J2ME_COMPAT_REPORT;
    if (routeKey == "app_permission_detail") return NokiaUiScreenId::APP_PERMISSION_DETAIL;
    if (routeKey == "permission_history") return NokiaUiScreenId::PERMISSION_HISTORY;
    // Phase 3: Browser
    if (routeKey == "web_home") return NokiaUiScreenId::WEB_HOME;
    if (routeKey == "browser_address_bar") return NokiaUiScreenId::BROWSER_ADDRESS_BAR;
    if (routeKey == "web_browser_view") return NokiaUiScreenId::WEB_BROWSER_VIEW;
    if (routeKey == "bookmarks_list") return NokiaUiScreenId::BOOKMARKS_LIST;
    if (routeKey == "browser_downloads") return NokiaUiScreenId::BROWSER_DOWNLOADS;
    if (routeKey == "browser_tabs") return NokiaUiScreenId::BROWSER_TABS;
    if (routeKey == "browser_page_info") return NokiaUiScreenId::BROWSER_PAGE_INFO;
    if (routeKey == "browser_settings") return NokiaUiScreenId::BROWSER_SETTINGS;
    return NokiaUiScreenId::OTHER;
}

std::string NokiaUiEngine::mainMenuRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, mainMenuItemCount() - 1);
    return kMainMenuRoutes[safe];
}

std::string NokiaUiEngine::settingsHomeRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, settingsHomeItemCount() - 1);
    return kSettingsHomeRoutes[safe];
}

std::string NokiaUiEngine::messagingHomeRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, messagingHomeItemCount() - 1);
    return kMessagingHomeRoutes[safe];
}

std::string NokiaUiEngine::callRegisterHomeRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, callRegisterHomeItemCount() - 1);
    return kCallRegisterHomeRoutes[safe];
}

std::string NokiaUiEngine::profileIdForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, profilesItemCount() - 1);
    return kProfileIds[safe];
}

std::string NokiaUiEngine::mediaHomeRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, mediaHomeItemCount() - 1);
    return kMediaHomeRoutes[safe];
}

std::string NokiaUiEngine::organiserHomeRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, organiserHomeItemCount() - 1);
    return kOrganiserHomeRoutes[safe];
}

std::string NokiaUiEngine::webHomeRouteForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, webHomeItemCount() - 1);
    return kWebHomeRoutes[safe];
}

std::string NokiaUiEngine::shortcutIdForIndex(int32_t index) {
    const int32_t safe = std::clamp(index, 0, shortcutsItemCount() - 1);
    return kShortcutIds[safe];
}

NokiaUiSoftkeys NokiaUiEngine::defaultSoftkeysFor(NokiaUiScreenId screenId) {
    switch (screenId) {
        case NokiaUiScreenId::STANDBY:
            return {"Go to", "Menu", "Names"};
        case NokiaUiScreenId::MAIN_MENU:
            return {"Options", "Select", "Back"};
        case NokiaUiScreenId::SETTINGS_HOME:
            return {"Select", "Open", "Back"};
        case NokiaUiScreenId::PROFILES_LIST:
            return {"Options", "Activate", "Back"};
        case NokiaUiScreenId::PROFILE_EDIT:
            return {"Save", "Change", "Back"};
        case NokiaUiScreenId::EMERGENCY_ALERTS_SETTINGS:
        case NokiaUiScreenId::ACCESSIBILITY_SETTINGS:
        case NokiaUiScreenId::ENHANCEMENTS_SETTINGS:
            return {"Select", "Toggle", "Back"};
        case NokiaUiScreenId::THEME_PICKER:
        case NokiaUiScreenId::WALLPAPER_PICKER:
            return {"Options", "Apply", "Back"};
        case NokiaUiScreenId::DEVICE_INFO:
        case NokiaUiScreenId::CONTACT_MEMORY:
        case NokiaUiScreenId::POSITIONING_LOG:
            return {"", "", "Back"};
        case NokiaUiScreenId::CONTACTS_LIST:
        case NokiaUiScreenId::CONTACT_GROUPS:
            return {"Options", "View", "Back"};
        case NokiaUiScreenId::CONTACT_DETAIL:
        case NokiaUiScreenId::VOICE_MAILBOX:
            return {"Options", "Call", "Back"};
        case NokiaUiScreenId::SPEED_DIAL:
            return {"Assign", "Assign", "Back"};
        case NokiaUiScreenId::BUSINESS_CARD:
        case NokiaUiScreenId::MESSAGE_SEND_TO:
        case NokiaUiScreenId::SERVICE_COMMANDS:
        case NokiaUiScreenId::INSTANT_MESSAGING:
            return {"Options", "Send", "Back"};
        case NokiaUiScreenId::MESSAGING_HOME:
        case NokiaUiScreenId::CALL_REGISTER_HOME:
        case NokiaUiScreenId::MESSAGE_SETTINGS:
            return {"Options", "Select", "Back"};
        case NokiaUiScreenId::MAIL_HOME:
            return {"Options", "Open", "Back"};
        case NokiaUiScreenId::EMAIL_SETTINGS:
            return {"Options", "Edit", "Back"};
        case NokiaUiScreenId::MESSAGE_READ:
            return {"Options", "Reply", "Back"};
        case NokiaUiScreenId::MESSAGE_TEMPLATES:
            return {"Options", "Use", "Back"};
        case NokiaUiScreenId::CALL_TIMERS:
        case NokiaUiScreenId::DATA_COUNTERS:
            return {"Reset", "Reset", "Back"};
        case NokiaUiScreenId::MESSAGE_LOG:
        case NokiaUiScreenId::PERMISSION_HISTORY:
            return {"Clear", "", "Back"};
        // Phase 3 softkeys matching S40Screen.kt
        case NokiaUiScreenId::GO_TO_SHORTCUTS:
        case NokiaUiScreenId::SIM_SERVICES:
            return {"Options", "Select", "Back"};
        case NokiaUiScreenId::DIALER:
            return {"Options", "Call", "Clear"};
        case NokiaUiScreenId::ACTIVE_CALL:
            return {"Options", "Mute", "Loudsp."};
        case NokiaUiScreenId::EMERGENCY_ALERTS_HISTORY:
            return {"Clear", "OK", "Back"};
        case NokiaUiScreenId::GALLERY_HOME:
        case NokiaUiScreenId::GALLERY_FOLDER:
        case NokiaUiScreenId::FILE_MANAGER_HOME:
        case NokiaUiScreenId::FILE_MANAGER_FOLDER:
        case NokiaUiScreenId::CALENDAR_MONTH:
        case NokiaUiScreenId::NOTES_LIST:
        case NokiaUiScreenId::APPLICATIONS_HOME:
        case NokiaUiScreenId::APP_CATEGORY:
        case NokiaUiScreenId::WEB_BROWSER_VIEW:
        case NokiaUiScreenId::BOOKMARKS_LIST:
        case NokiaUiScreenId::BROWSER_DOWNLOADS:
        case NokiaUiScreenId::BROWSER_TABS:
            return {"Options", "Open", "Back"};
        case NokiaUiScreenId::FILE_DETAIL:
            return {"Options", "Zoom+", "Back"};
        case NokiaUiScreenId::IMAGE_EDITOR:
            return {"Options", "Apply", "Back"};
        case NokiaUiScreenId::SLIDESHOW:
        case NokiaUiScreenId::VIDEO_PLAYER:
            return {"Options", "Pause", "Back"};
        case NokiaUiScreenId::MEDIA_HOME:
        case NokiaUiScreenId::ORGANISER_HOME:
        case NokiaUiScreenId::WEB_HOME:
            return {"Select", "Open", "Back"};
        case NokiaUiScreenId::CAMERA_APP:
            return {"Options", "Capture", "Back"};
        case NokiaUiScreenId::VIDEO_RECORDER:
        case NokiaUiScreenId::VOICE_RECORDER:
            return {"Options", "Record", "Back"};
        case NokiaUiScreenId::MUSIC_PLAYER:
        case NokiaUiScreenId::FM_RADIO:
            return {"Options", "Play", "Back"};
        case NokiaUiScreenId::EQUALIZER_SETTINGS:
            return {"Select", "Apply", "Back"};
        case NokiaUiScreenId::ALARM_CLOCK:
        case NokiaUiScreenId::TO_DO_LIST:
            return {"Options", "Toggle", "Back"};
        case NokiaUiScreenId::NOTE_EDIT:
            return {"Options", "Save", "Back"};
        case NokiaUiScreenId::CALCULATOR:
            return {"Options", "=", "Back"};
        case NokiaUiScreenId::COUNTDOWN_TIMER:
        case NokiaUiScreenId::STOPWATCH:
            return {"Options", "Start", "Back"};
        case NokiaUiScreenId::WORLD_CLOCK:
            return {"Options", "City", "Back"};
        case NokiaUiScreenId::J2ME_RUNNER:
            return {"Options", "Action", "Pause"};
        case NokiaUiScreenId::J2ME_INSTALLER:
            return {"Options", "Install", "Back"};
        case NokiaUiScreenId::J2ME_COMPAT_REPORT:
        case NokiaUiScreenId::BROWSER_PAGE_INFO:
            return {"", "", "Back"};
        case NokiaUiScreenId::APP_PERMISSION_DETAIL:
            return {"Options", "Change", "Back"};
        case NokiaUiScreenId::BROWSER_ADDRESS_BAR:
            return {"Options", "Go", "Back"};
        case NokiaUiScreenId::BROWSER_SETTINGS:
            return {"Select", "Toggle", "Back"};
        case NokiaUiScreenId::CALL_DIVERT_SETTINGS:
        case NokiaUiScreenId::CALL_BARRING_SETTINGS:
        case NokiaUiScreenId::ACCESS_CODES_SETTINGS:
        case NokiaUiScreenId::BOOT_SETTINGS:
            return {"Select", "Change", "Back"};
        case NokiaUiScreenId::WIFI_HOTSPOT:
            return {"Options", "Open", "Back"};
        case NokiaUiScreenId::WIFI_MANAGER:
            return {"Options", "Select", "Back"};
        case NokiaUiScreenId::WIFI_NETWORKS:
            return {"Options", "Connect", "Back"};
        default:
            return {"Select", "Select", "Back"};
    }
}

std::string NokiaUiEngine::statusSummary() const {
    std::ostringstream os;
    os << currentRoute()
       << "[idx=" << currentSelectedIndex()
       << "/" << currentItemCount()
       << ",depth=" << backstackDepth() << "]";
    if (overlayType_ == NokiaUiOverlayType::CONTEXT_MENU) {
        os << "|ov=menu[" << contextMenuIndex_ << "/" << contextMenuCount_ << "]";
    } else if (overlayType_ == NokiaUiOverlayType::DIALOG) {
        os << "|ov=dlg";
    }
    return os.str();
}

} // namespace nokia
