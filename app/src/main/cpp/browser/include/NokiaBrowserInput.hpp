#ifndef NOKIA_BROWSER_INPUT_HPP
#define NOKIA_BROWSER_INPUT_HPP

#include "NokiaBrowserTypes.hpp"
#include "../../hal/nokia_hal.h"
#include <string>

namespace nokia::browser {

/**
 * Translates Nokia HAL physical keypad events into either:
 * 1) Webpage browsing shortcuts & 4-way D-pad navigation, or
 * 2) Multi-tap / numeric URL & search editing without a touchscreen keyboard.
 */
class NokiaBrowserInput {
public:
    [[nodiscard]] static BrowserNavigationCommand mapPageKey(
        NokiaKeyCode code,
        bool isLongPress,
        int32_t repeatTicks
    );

    void beginUrlEdit(const std::string& initialText, KeypadInputMode mode = KeypadInputMode::ABC_LOWER);
    void setInputMode(KeypadInputMode mode) noexcept { mode_ = mode; }
    [[nodiscard]] KeypadInputMode inputMode() const noexcept { return mode_; }
    [[nodiscard]] const std::string& buffer() const noexcept { return buffer_; }

    bool handleEditorKey(NokiaKeyCode code, uint64_t nowMs);
    void commitPendingTap() noexcept;
    void backspace();

private:
    static const char* multiTapCharsForKey(NokiaKeyCode code) noexcept;

    std::string buffer_;
    KeypadInputMode mode_ = KeypadInputMode::ABC_LOWER;
    NokiaKeyCode lastTapKey_ = NOKIA_KEY_NONE;
    uint64_t lastTapMs_ = 0ULL;
    uint32_t tapIndex_ = 0U;
};

} // namespace nokia::browser

#endif // NOKIA_BROWSER_INPUT_HPP
