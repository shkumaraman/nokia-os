#ifndef NOKIA_INPUT_SERVICE_HPP
#define NOKIA_INPUT_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

/**
 * Pure C++20 Nokia S40 OS Keypad Multi-Tap & T9 Predictive Input Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 * Language codes: "en", "es", "fr", "de" + all 22 Eighth Schedule Indian languages (26 total).
 * Input modes: 0=Abc, 1=abc, 2=ABC, 3=T9, 4=123.
 */
class NokiaInputService {
public:
    static constexpr int32_t kModeAbcTitle = 0;
    static constexpr int32_t kModeAbcLower = 1;
    static constexpr int32_t kModeAbcUpper = 2;
    static constexpr int32_t kModeT9Lower = 3;
    static constexpr int32_t kModeNumeric = 4;

    // Input types (mirrors Android InputType semantics for OS keypad routing):
    // 0=TEXT, 1=NUMBER, 2=PHONE, 3=PASSWORD, 4=PIN, 5=DATE, 6=TIME, 7=EMAIL, 8=URL
    static constexpr int32_t kTypeText = 0;
    static constexpr int32_t kTypeNumber = 1;
    static constexpr int32_t kTypePhone = 2;
    static constexpr int32_t kTypePassword = 3;
    static constexpr int32_t kTypePin = 4;
    static constexpr int32_t kTypeDate = 5;
    static constexpr int32_t kTypeTime = 6;
    static constexpr int32_t kTypeEmail = 7;
    static constexpr int32_t kTypeUrl = 8;

    static constexpr int32_t kSymbolPickerColumns = 5;
    static constexpr int32_t kSymbolTabEmoji = 0;
    static constexpr int32_t kSymbolTabSymbol = 1;

    enum class SymbolPickerAction : int32_t {
        NONE = 0,
        UPDATE = 1,
        INSERT = 2,
        CLOSE = 3
    };

    struct SymbolPickerNavResult {
        SymbolPickerAction action = SymbolPickerAction::NONE;
        int32_t activeTab = kSymbolTabEmoji;
        bool inTabBar = true;
        int32_t selectedIndex = 0;
    };

    [[nodiscard]] static int32_t nextMode(int32_t mode) noexcept;
    [[nodiscard]] static int32_t defaultModeForType(int32_t inputType) noexcept;
    [[nodiscard]] static bool isNumericOnlyType(int32_t inputType) noexcept;
    [[nodiscard]] static bool isPasswordType(int32_t inputType) noexcept;
    [[nodiscard]] static bool allowsModeSwitch(int32_t inputType) noexcept;
    [[nodiscard]] static int32_t inputTypeFromHtmlType(const std::string& htmlType) noexcept;
    [[nodiscard]] static std::string formatDateDigits(const std::string& rawDigits);
    [[nodiscard]] static std::string formatTimeDigits(const std::string& rawDigits);
    [[nodiscard]] static std::string badgeFor(int32_t mode, const std::string& langCode);
    [[nodiscard]] static std::string wordToT9Digits(const std::string& word);
    [[nodiscard]] static std::vector<std::string> t9Candidates(const std::string& digits);
    [[nodiscard]] static std::string multiTapChars(char keyChar, const std::string& langCode);
    [[nodiscard]] static std::string charForMultiTap(
        char keyChar,
        int32_t tapCount,
        int32_t mode,
        const std::string& langCode
    );
    [[nodiscard]] static const std::vector<std::string>& emojiPalette();
    [[nodiscard]] static const std::vector<std::string>& symbolPalette();
    [[nodiscard]] static SymbolPickerNavResult symbolPickerHandleKey(
        int32_t activeTab,
        bool inTabBar,
        int32_t selectedIndex,
        int32_t keyCode
    ) noexcept;
};

} // namespace nokia

#endif // NOKIA_INPUT_SERVICE_HPP
