#ifndef NOKIA_CHROMIUM_MEMORY_POLICY_HPP
#define NOKIA_CHROMIUM_MEMORY_POLICY_HPP

#include "../../include/NokiaBrowserTypes.hpp"
#include <string>
#include <vector>

namespace nokia::browser {

/**
 * Generates Chromium Content API command-line switches and runtime budget settings
 * tailored for 512 MB - 1 GB+ feature-phone hardware WITHOUT disabling sandboxing,
 * TLS validation, or origin isolation.
 */
class ChromiumMemoryPolicy {
public:
    [[nodiscard]] static BrowserMemoryPolicy defaultForRamMb(int32_t systemRamMb) noexcept;
    [[nodiscard]] static std::vector<std::string> buildCommandLineSwitches(
        const BrowserMemoryPolicy& policy,
        const BrowserSecurityPolicy& security
    );
    [[nodiscard]] static std::string diagnosticSummary(const BrowserMemoryPolicy& policy);
};

} // namespace nokia::browser

#endif // NOKIA_CHROMIUM_MEMORY_POLICY_HPP
