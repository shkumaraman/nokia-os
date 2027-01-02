#include "../include/NokiaBrowserInput.hpp"

#include <cctype>
#include <cstring>

namespace nokia::browser {

BrowserNavigationCommand NokiaBrowserInput::mapPageKey(
    NokiaKeyCode code,
    bool isLongPress,
    int32_t repeatTicks
) {
    BrowserNavigationCommand cmd;
    cmd.repeatMultiplier = isLongPress ? (repeatTicks > 0 ? repeatTicks + 1 : 2) : 1;

    switch (code) {
        case NOKIA_KEY_SOFT_LEFT:
            // Classic Nokia Series 40 convention: Left Softkey = Options
            cmd.type = BrowserNavigationCommand::Type::OPEN_OPTIONS;
            break;
        case NOKIA_KEY_SOFT_RIGHT:
            // Classic Nokia Series 40 convention: Right Softkey = Back
            cmd.type = BrowserNavigationCommand::Type::GO_BACK;
            break;
        case NOKIA_KEY_SELECT:
        case NOKIA_KEY_NUM_5:
            cmd.type = BrowserNavigationCommand::Type::ACTIVATE_FOCUSED;
            break;
        case NOKIA_KEY_NUM_0:
            cmd.type = BrowserNavigationCommand::Type::OPEN_URL_BAR;
            break;
        case NOKIA_KEY_NUM_1:
            cmd.type = BrowserNavigationCommand::Type::OPEN_HOME;
            break;
        case NOKIA_KEY_NUM_3:
            cmd.type = BrowserNavigationCommand::Type::OPEN_BOOKMARKS;
            break;
        case NOKIA_KEY_NUM_7:
            cmd.type = BrowserNavigationCommand::Type::SCROLL_TOP;
            break;
        case NOKIA_KEY_NUM_9:
            cmd.type = BrowserNavigationCommand::Type::SCROLL_BOTTOM;
            break;
        case NOKIA_KEY_STAR:
            cmd.type = BrowserNavigationCommand::Type::ZOOM_OUT;
            break;
        case NOKIA_KEY_HASH:
            cmd.type = BrowserNavigationCommand::Type::ZOOM_IN;
            break;
        case NOKIA_KEY_UP:
        case NOKIA_KEY_NUM_2:
            cmd.type = BrowserNavigationCommand::Type::FOCUS_NEXT;
            cmd.direction = FocusDirection::UP;
            break;
        case NOKIA_KEY_DOWN:
        case NOKIA_KEY_NUM_8:
            cmd.type = BrowserNavigationCommand::Type::FOCUS_NEXT;
            cmd.direction = FocusDirection::DOWN;
            break;
        case NOKIA_KEY_LEFT:
        case NOKIA_KEY_NUM_4:
            cmd.type = BrowserNavigationCommand::Type::FOCUS_NEXT;
            cmd.direction = FocusDirection::LEFT;
            break;
        case NOKIA_KEY_RIGHT:
        case NOKIA_KEY_NUM_6:
            cmd.type = BrowserNavigationCommand::Type::FOCUS_NEXT;
            cmd.direction = FocusDirection::RIGHT;
            break;
        default:
            break;
    }
    return cmd;
}

const char* NokiaBrowserInput::multiTapCharsForKey(NokiaKeyCode code) noexcept {
    switch (code) {
        case NOKIA_KEY_NUM_1: return ".,:/?-_@1";
        case NOKIA_KEY_NUM_2: return "abc2";
        case NOKIA_KEY_NUM_3: return "def3";
        case NOKIA_KEY_NUM_4: return "ghi4";
        case NOKIA_KEY_NUM_5: return "jkl5";
        case NOKIA_KEY_NUM_6: return "mno6";
        case NOKIA_KEY_NUM_7: return "pqrs7";
        case NOKIA_KEY_NUM_8: return "tuv8";
        case NOKIA_KEY_NUM_9: return "wxyz9";
        case NOKIA_KEY_NUM_0: return " 0";
        case NOKIA_KEY_STAR: return ".*+";
        default: return "";
    }
}

void NokiaBrowserInput::beginUrlEdit(const std::string& initialText, KeypadInputMode mode) {
    buffer_ = initialText;
    mode_ = mode;
    commitPendingTap();
}

void NokiaBrowserInput::commitPendingTap() noexcept {
    lastTapKey_ = NOKIA_KEY_NONE;
    lastTapMs_ = 0ULL;
    tapIndex_ = 0U;
}

void NokiaBrowserInput::backspace() {
    commitPendingTap();
    if (!buffer_.empty()) {
        buffer_.pop_back();
    }
}

bool NokiaBrowserInput::handleEditorKey(NokiaKeyCode code, uint64_t nowMs) {
    if (code == NOKIA_KEY_HASH) {
        commitPendingTap();
        switch (mode_) {
            case KeypadInputMode::ABC_LOWER: mode_ = KeypadInputMode::ABC_UPPER; break;
            case KeypadInputMode::ABC_UPPER: mode_ = KeypadInputMode::NUMERIC; break;
            case KeypadInputMode::NUMERIC: mode_ = KeypadInputMode::ABC_LOWER; break;
            case KeypadInputMode::T9: mode_ = KeypadInputMode::ABC_LOWER; break;
        }
        return true;
    }

    if (mode_ == KeypadInputMode::NUMERIC) {
        char ch = '\0';
        if (code >= NOKIA_KEY_NUM_0 && code <= NOKIA_KEY_NUM_9) {
            ch = static_cast<char>('0' + (code - NOKIA_KEY_NUM_0));
        } else if (code == NOKIA_KEY_STAR) {
            ch = '.';
        }
        if (ch != '\0') {
            buffer_.push_back(ch);
            return true;
        }
        return false;
    }

    const char* chars = multiTapCharsForKey(code);
    const size_t len = std::strlen(chars);
    if (len == 0) return false;

    const bool sameKeyWithinWindow = (code == lastTapKey_) && (nowMs >= lastTapMs_) && ((nowMs - lastTapMs_) < 850ULL);
    if (sameKeyWithinWindow && !buffer_.empty()) {
        tapIndex_ = (tapIndex_ + 1U) % static_cast<uint32_t>(len);
        char ch = chars[tapIndex_];
        if (mode_ == KeypadInputMode::ABC_UPPER) {
            ch = static_cast<char>(std::toupper(static_cast<unsigned char>(ch)));
        }
        buffer_.back() = ch;
    } else {
        tapIndex_ = 0U;
        char ch = chars[0];
        if (mode_ == KeypadInputMode::ABC_UPPER) {
            ch = static_cast<char>(std::toupper(static_cast<unsigned char>(ch)));
        }
        buffer_.push_back(ch);
    }

    lastTapKey_ = code;
    lastTapMs_ = nowMs;
    return true;
}

} // namespace nokia::browser
