#ifndef NOKIA_STRINGS_HPP
#define NOKIA_STRINGS_HPP

#include <cstddef>
#include <cstdint>
#include <string_view>

namespace nokia {

inline constexpr const char* OS_NAME = "Nokia S40";

enum class NokiaStringId : uint8_t {
    Menu = 0,
    GoTo,
    Names,
    Options,
    Back,
    Select,
    Ok,
    Cancel,
    Exit,
    Clear,
    Messaging,
    Contacts,
    CallRegister,
    Settings,
    Gallery,
    Files,
    Media,
    Camera,
    Organiser,
    Games,
    Applications,
    Web,
    Unlock,
    KeypadLocked,
    Count
};

struct NokiaStringTable {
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

[[nodiscard]] const NokiaStringTable& getNokiaStringTable(std::string_view langCode) noexcept;
[[nodiscard]] const char* getNokiaString(std::string_view langCode, NokiaStringId id) noexcept;
[[nodiscard]] size_t nokiaStringLocaleCount() noexcept;

}

#endif
