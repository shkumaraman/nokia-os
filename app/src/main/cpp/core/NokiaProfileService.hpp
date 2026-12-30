#ifndef NOKIA_PROFILE_SERVICE_HPP
#define NOKIA_PROFILE_SERVICE_HPP

#include <cstdint>
#include <string>

namespace nokia {

struct NokiaProfileDefaults {
    std::string id;
    std::string displayName;
    std::string ringtone;
    std::string ringingType;
    int32_t ringVolume = 3;
    bool vibratingAlert = true;
    std::string messageTone;
    int32_t keypadToneLevel = 1;
    bool warningTones = true;
};

/**
 * Pure C++20 Nokia S40 OS Sound Profile Service.
 * Canonical defaults for General, Silent, Meeting, Outdoor, and Pager profiles.
 */
class NokiaProfileService {
public:
    [[nodiscard]] static std::string normalizeProfileId(const std::string& rawId);
    [[nodiscard]] static NokiaProfileDefaults defaultsFor(const std::string& rawId);
};

} // namespace nokia

#endif // NOKIA_PROFILE_SERVICE_HPP
