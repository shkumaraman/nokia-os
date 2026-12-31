#include "../../core/NokiaOsCore.hpp"
#include "../../core/NokiaFontEngine.hpp"
#include <cstdint>

extern "C" {

const char* nokia_os_runtime_standard(void) {
    return "NokiaOS Core (Pure C++20 / C17 HAL)";
}

int32_t nokia_os_load_fonts(const char* dirPath) {
    if (dirPath == nullptr || dirPath[0] == '\0') {
        const size_t n = nokia::NokiaFontEngine::instance().loadFontsFromDirectory("/usr/share/fonts/nokia");
        return static_cast<int32_t>(n);
    }
    return static_cast<int32_t>(nokia::NokiaFontEngine::instance().loadFontsFromDirectory(dirPath));
}

} // extern "C"
