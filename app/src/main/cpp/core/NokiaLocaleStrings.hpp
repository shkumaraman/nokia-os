#ifndef NOKIA_LOCALE_STRINGS_HPP
#define NOKIA_LOCALE_STRINGS_HPP

#include <cstddef>
#include <string_view>

namespace nokia {

/**
 * Pure C++20 localized UI string table for all 26 Nokia OS languages
 * (English, Spanish, French, German + all 22 Eighth Schedule Indian languages).
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 */
struct NokiaLocaleStrings {
    const char* code;
    const char* menu;
    const char* goTo;
    const char* names;
    const char* options;
    const char* back;
    const char* select;
    const char* ok;
    const char* cancel;
    const char* exit;
    const char* clear;
    const char* messaging;
    const char* contacts;
    const char* callRegister;
    const char* settings;
    const char* gallery;
    const char* files;
    const char* media;
    const char* camera;
    const char* organiser;
    const char* games;
    const char* applications;
    const char* web;
    const char* unlock;
    const char* keypadLocked;
};

[[nodiscard]] const NokiaLocaleStrings& getNokiaLocaleStrings(std::string_view langCode) noexcept;
[[nodiscard]] size_t nokiaLocaleCount() noexcept;

} // namespace nokia

#endif // NOKIA_LOCALE_STRINGS_HPP
