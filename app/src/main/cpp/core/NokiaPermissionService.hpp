#ifndef NOKIA_PERMISSION_SERVICE_HPP
#define NOKIA_PERMISSION_SERVICE_HPP

#include <cstdint>
#include <set>
#include <string>
#include <utility>
#include <vector>

namespace nokia {

enum class NokiaSandboxPermission : int32_t {
    INTERNET = 0,
    FILE_ACCESS = 1,
    CAMERA = 2,
    MICROPHONE = 3,
    LOCATION = 4,
    CONTACTS = 5,
    CALL_LOGS = 6,
    PHONE = 7,
    SMS = 8,
    CALENDAR = 9,
    BLUETOOTH = 10,
    SENSORS = 11,
    VIBRATION = 12,
    NOTIFICATIONS = 13,
    MEDIA = 14,
    APP_STORAGE = 15
};

enum class NokiaPermissionDecision : int32_t {
    ASK_EVERY_TIME = 0,
    ONLY_THIS_TIME = 1,
    WHILE_USING = 2,
    DONT_ALLOW = 3
};

/**
 * Pure C++20 Nokia S40 OS Sandbox Permission Engine.
 * Owns MIDP token mapping, JAD/MANIFEST.MF declaration parsing, one-time grant policy,
 * and per-app session-only ("Only this time") allow state.
 */
class NokiaPermissionService {
public:
    [[nodiscard]] static bool supportsOneTime(NokiaSandboxPermission perm) noexcept;
    [[nodiscard]] static NokiaPermissionDecision nextDecisionCycle(NokiaPermissionDecision cur) noexcept;
    [[nodiscard]] static int32_t mapMidpPermissionToken(const std::string& rawToken);
    [[nodiscard]] static std::vector<int32_t> declaredPermissionsFromManifest(const std::string& rawManifest);

    void setSessionGrant(const std::string& appId, int32_t permId, bool granted);
    [[nodiscard]] bool hasSessionGrant(const std::string& appId, int32_t permId) const;
    void clearSessionForApp(const std::string& appId);
    void clearAllSessions();

private:
    std::set<std::pair<std::string, int32_t>> sessionAllowed_;
};

} // namespace nokia

#endif // NOKIA_PERMISSION_SERVICE_HPP
