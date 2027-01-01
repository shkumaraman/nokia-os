#ifndef NOKIA_INPUT_CONTROLLER_HPP
#define NOKIA_INPUT_CONTROLLER_HPP

#include <cstdint>
#include <functional>
#include <string>
#include <vector>

#include "../hal/nokia_hal.h"
#include "NokiaClipboard.hpp"
#include "NokiaInputService.hpp"
#include "NokiaTextEditor.hpp"

namespace nokia {

struct TextInputConfig {
    std::string title = "Enter text";
    std::string initialText;
    std::string hint;
    int32_t inputType = NokiaInputService::kTypeText;
    int32_t maxLength = 512;
    bool multiline = false;
    bool allowEmpty = false;
    std::string langCode = "en";
};

enum class InputKeyOutcome : int32_t {
    NONE = 0,
    HANDLED = 1,
    CONFIRMED = 2,
    CANCELLED = 3
};

/**
 * Pure C++20 Keypad Multi-Tap, T9 Predictive Input & Edge-to-Edge Symbol Picker Controller.
 * Zero dependency on Android IME, Compose, or JNI.
 * - Multi-tap timer (900ms auto-commit on osTick or on pressing another key / D-pad Right)
 * - T9 predictive mode with candidate cycling (* / Up / Down) and Space commit (0)
 * - '#' cycles Abc -> abc -> ABC -> T9 -> 123 (respecting numeric-only input types)
 * - '*' opens Full-Screen Edge-to-Edge Active-Theme Symbol Picker ([Emoji] [Symbol])
 * - Grapheme-safe backspace via NokiaTextEditor (deleting multi-byte emoji never corrupts UTF-8)
 */
class NokiaInputController {
public:
    static constexpr uint64_t kMultiTapTimeoutMs = 900ULL;

    void open(const TextInputConfig& cfg, std::function<void(const std::string&)> onCommit = {});
    void close();

    [[nodiscard]] bool isOpen() const noexcept { return open_; }
    [[nodiscard]] bool isSymbolPickerOpen() const noexcept { return symbolPickerOpen_; }
    [[nodiscard]] bool isOptionsMenuOpen() const noexcept { return optionsMenuOpen_; }

    void tick(uint64_t nowMs);
    InputKeyOutcome handleKey(NokiaKeyCode key, bool isLongPress, int32_t repeatCount, uint64_t nowMs);

    void setLanguage(const std::string& langCode);
    [[nodiscard]] const std::string& language() const noexcept { return cfg_.langCode; }

    [[nodiscard]] const TextInputConfig& config() const noexcept { return cfg_; }
    [[nodiscard]] int32_t inputMode() const noexcept { return inputMode_; }
    [[nodiscard]] std::string inputModeBadge() const;

    [[nodiscard]] const std::string& text() const noexcept { return editor_.text(); }
    [[nodiscard]] std::string displayText() const;
    [[nodiscard]] size_t caretByte() const noexcept { return editor_.caret(); }
    [[nodiscard]] size_t caretGraphemeIndex() const;
    [[nodiscard]] bool hasSelection() const noexcept { return editor_.hasSelection(); }
    [[nodiscard]] bool isSelectionMode() const noexcept { return editor_.isSelectionMode(); }

    // Pending multi-tap / T9 preview
    [[nodiscard]] bool hasPendingTap() const noexcept { return hasPendingTap_; }
    [[nodiscard]] const std::string& t9Digits() const noexcept { return t9Digits_; }
    [[nodiscard]] const std::vector<std::string>& t9Candidates() const noexcept { return t9Candidates_; }
    [[nodiscard]] int32_t t9CandidateIndex() const noexcept { return t9CandidateIndex_; }

    // Symbol picker state
    [[nodiscard]] int32_t symbolActiveTab() const noexcept { return symbolTab_; }
    [[nodiscard]] bool symbolInTabBar() const noexcept { return symbolInTabBar_; }
    [[nodiscard]] int32_t symbolSelectedIndex() const noexcept { return symbolIndex_; }

    // Options menu state
    [[nodiscard]] int32_t optionsIndex() const noexcept { return optionsIndex_; }
    [[nodiscard]] std::vector<std::string> optionLabels() const;

    [[nodiscard]] NokiaClipboard& clipboard() noexcept { return clipboard_; }
    [[nodiscard]] const NokiaClipboard& clipboard() const noexcept { return clipboard_; }

private:
    static char keyToChar(NokiaKeyCode key) noexcept;
    void commitPendingMultiTap();
    void commitT9Word(bool appendSpace);
    void refreshT9Candidates();
    bool handleSymbolPickerKey(NokiaKeyCode key);
    bool handleOptionsMenuKey(NokiaKeyCode key, uint64_t nowMs);
    void executeOption(int32_t index, uint64_t nowMs);
    void insertBounded(const std::string& chunk);
    void cycleInputMode();
    [[nodiscard]] int32_t resolvedCaseModeForCaret() const;

    bool open_ = false;
    bool closedAsCancelled_ = false;
    TextInputConfig cfg_{};
    std::function<void(const std::string&)> onCommit_{};
    NokiaTextEditor editor_{""};
    NokiaClipboard clipboard_{};
    int32_t inputMode_ = NokiaInputService::kModeAbcTitle;

    // Multi-tap state
    bool hasPendingTap_ = false;
    char pendingKeyChar_ = '\0';
    int32_t pendingTapCount_ = 0;
    size_t pendingCharBytes_ = 0;
    uint64_t lastTapMs_ = 0;

    // T9 composing state
    std::string t9Digits_;
    std::vector<std::string> t9Candidates_;
    int32_t t9CandidateIndex_ = 0;

    // Full-screen symbol picker state
    bool symbolPickerOpen_ = false;
    int32_t symbolTab_ = NokiaInputService::kSymbolTabEmoji;
    bool symbolInTabBar_ = false;
    int32_t symbolIndex_ = 0;

    // Context options menu state
    bool optionsMenuOpen_ = false;
    int32_t optionsIndex_ = 0;
    bool replaceInitialOnDigit_ = false;
};

} // namespace nokia

#endif // NOKIA_INPUT_CONTROLLER_HPP
