#ifndef NOKIA_INPUT_SERVICE_HPP
#define NOKIA_INPUT_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

/**
 * Pure C++20 Nokia S40 OS Keypad Multi-Tap & T9 Predictive Input Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 * Language codes: "en", "es", "fr", "de", "hi".
 * Input modes: 0=Abc, 1=abc, 2=ABC, 3=T9, 4=123.
 */
class NokiaInputService {
public:
    static constexpr int32_t kModeAbcTitle = 0;
    static constexpr int32_t kModeAbcLower = 1;
    static constexpr int32_t kModeAbcUpper = 2;
    static constexpr int32_t kModeT9Lower = 3;
    static constexpr int32_t kModeNumeric = 4;

    [[nodiscard]] static int32_t nextMode(int32_t mode) noexcept;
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
};

} // namespace nokia

#endif // NOKIA_INPUT_SERVICE_HPP
