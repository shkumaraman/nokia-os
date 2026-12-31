#include "NokiaLocaleStrings.hpp"
#include "NokiaStrings.hpp"

#include <array>

namespace nokia {

namespace {

NokiaLocaleStrings toLocaleView(const NokiaStringTable& t) noexcept {
    return NokiaLocaleStrings{
        t.code,
        t.menu,
        t.goTo,
        t.names,
        t.options,
        t.back,
        t.select,
        t.ok,
        t.cancel,
        t.exit,
        t.clear,
        t.messaging,
        t.contacts,
        t.callRegister,
        t.settings,
        t.gallery,
        t.files,
        t.media,
        t.camera,
        t.organiser,
        t.games,
        t.applications,
        t.web,
        t.unlock,
        t.keypadLocked
    };
}

constexpr std::array<std::string_view, 26> kCodes = {
    "en", "es", "fr", "de",
    "as", "bn", "brx", "doi", "gu", "hi", "kn", "ks", "kok", "mai", "ml",
    "mni", "mr", "ne", "or", "pa", "sa", "sat", "sd", "ta", "te", "ur"
};

const std::array<NokiaLocaleStrings, 26>& localeCache() noexcept {
    static const std::array<NokiaLocaleStrings, 26> kCache = [] {
        std::array<NokiaLocaleStrings, 26> out{};
        for (size_t i = 0; i < kCodes.size(); ++i) {
            out[i] = toLocaleView(getNokiaStringTable(kCodes[i]));
        }
        return out;
    }();
    return kCache;
}

}

const NokiaLocaleStrings& getNokiaLocaleStrings(std::string_view langCode) noexcept {
    const auto& cache = localeCache();
    for (size_t i = 0; i < kCodes.size(); ++i) {
        if (kCodes[i] == langCode) {
            return cache[i];
        }
    }
    return cache[0];
}

size_t nokiaLocaleCount() noexcept {
    return nokiaStringLocaleCount();
}

}
