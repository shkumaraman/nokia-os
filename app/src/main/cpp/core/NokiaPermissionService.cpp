#include "NokiaPermissionService.hpp"

#include <algorithm>
#include <cctype>
#include <unordered_set>

namespace nokia {

namespace {

std::string toLowerTrim(const std::string& raw) {
    size_t start = 0;
    while (start < raw.size() && std::isspace(static_cast<unsigned char>(raw[start]))) {
        start++;
    }
    size_t end = raw.size();
    while (end > start && std::isspace(static_cast<unsigned char>(raw[end - 1]))) {
        end--;
    }
    std::string out;
    out.reserve(end - start);
    for (size_t i = start; i < end; ++i) {
        out.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(raw[i]))));
    }
    return out;
}

bool contains(const std::string& s, const char* needle) {
    return s.find(needle) != std::string::npos;
}

bool endsWith(const std::string& s, const char* suffix) {
    const std::string suf(suffix);
    if (s.size() < suf.size()) return false;
    return s.compare(s.size() - suf.size(), suf.size(), suf) == 0;
}

std::string unfoldManifest(const std::string& raw) {
    std::string out;
    out.reserve(raw.size());
    for (size_t i = 0; i < raw.size(); ++i) {
        if (raw[i] == '\r' && i + 2 < raw.size() && raw[i + 1] == '\n' && raw[i + 2] == ' ') {
            i += 2;
            continue;
        }
        if (raw[i] == '\n' && i + 1 < raw.size() && raw[i + 1] == ' ') {
            i += 1;
            continue;
        }
        out.push_back(raw[i]);
    }
    return out;
}

} // namespace

bool NokiaPermissionService::supportsOneTime(NokiaSandboxPermission perm) noexcept {
    return perm == NokiaSandboxPermission::CAMERA ||
           perm == NokiaSandboxPermission::MICROPHONE ||
           perm == NokiaSandboxPermission::LOCATION;
}

NokiaPermissionDecision NokiaPermissionService::nextDecisionCycle(NokiaPermissionDecision cur) noexcept {
    switch (cur) {
        case NokiaPermissionDecision::ASK_EVERY_TIME: return NokiaPermissionDecision::WHILE_USING;
        case NokiaPermissionDecision::WHILE_USING: return NokiaPermissionDecision::DONT_ALLOW;
        case NokiaPermissionDecision::DONT_ALLOW:
        case NokiaPermissionDecision::ONLY_THIS_TIME:
        default: return NokiaPermissionDecision::ASK_EVERY_TIME;
    }
}

int32_t NokiaPermissionService::mapMidpPermissionToken(const std::string& rawToken) {
    const std::string t = toLowerTrim(rawToken);
    if (t.empty()) return -1;

    if (contains(t, "http") || contains(t, "https") || contains(t, "socket") ||
        contains(t, "ssl") || contains(t, "datagram") ||
        contains(t, "internet") || contains(t, "network")) {
        return static_cast<int32_t>(NokiaSandboxPermission::INTERNET);
    }
    if (contains(t, "connector.file") || contains(t, "file.read") ||
        contains(t, "file.write") || contains(t, "file_access") ||
        contains(t, "fileconnection") || contains(t, "filesystemregistry")) {
        return static_cast<int32_t>(NokiaSandboxPermission::FILE_ACCESS);
    }
    if (contains(t, "videocontrol") || contains(t, "getsnapshot") ||
        contains(t, "capture://video") || contains(t, "capture://image") || contains(t, "camera")) {
        return static_cast<int32_t>(NokiaSandboxPermission::CAMERA);
    }
    if (contains(t, "recordcontrol") || contains(t, "capture://audio") ||
        contains(t, "microphone") || contains(t, "audio_record")) {
        return static_cast<int32_t>(NokiaSandboxPermission::MICROPHONE);
    }
    if (contains(t, "location") || contains(t, "lbs")) {
        return static_cast<int32_t>(NokiaSandboxPermission::LOCATION);
    }
    if (contains(t, "calllog") || contains(t, "call_log") ||
        contains(t, "call.history") || contains(t, "callhistory")) {
        return static_cast<int32_t>(NokiaSandboxPermission::CALL_LOGS);
    }
    if (contains(t, "pim.event") || contains(t, "pim.todo") || contains(t, "calendar")) {
        return static_cast<int32_t>(NokiaSandboxPermission::CALENDAR);
    }
    if (contains(t, "pim.contact") || contains(t, "contacts")) {
        return static_cast<int32_t>(NokiaSandboxPermission::CONTACTS);
    }
    if (contains(t, "sms") || contains(t, "mms") || contains(t, "messaging")) {
        return static_cast<int32_t>(NokiaSandboxPermission::SMS);
    }
    if (contains(t, "telephony") || contains(t, "phone") || contains(t, "dial") ||
        t == "call" || endsWith(t, ".call")) {
        return static_cast<int32_t>(NokiaSandboxPermission::PHONE);
    }
    if (contains(t, "bluetooth") || contains(t, "btspp") || contains(t, "btl2cap")) {
        return static_cast<int32_t>(NokiaSandboxPermission::BLUETOOTH);
    }
    if (contains(t, "sensor") || contains(t, "accelerometer") || contains(t, "gyro")) {
        return static_cast<int32_t>(NokiaSandboxPermission::SENSORS);
    }
    if (contains(t, "vibrat")) {
        return static_cast<int32_t>(NokiaSandboxPermission::VIBRATION);
    }
    if (contains(t, "pushregistry") || contains(t, "notification")) {
        return static_cast<int32_t>(NokiaSandboxPermission::NOTIFICATIONS);
    }
    if (contains(t, "media") || contains(t, "player") ||
        contains(t, "image") || contains(t, "photo") ||
        contains(t, "video") || contains(t, "audio") ||
        contains(t, "gallery") || contains(t, "music") ||
        contains(t, "recording")) {
        return static_cast<int32_t>(NokiaSandboxPermission::MEDIA);
    }
    if (contains(t, "rms") || contains(t, "app_storage") || contains(t, "recordstore")) {
        return static_cast<int32_t>(NokiaSandboxPermission::APP_STORAGE);
    }
    return -1;
}

std::vector<int32_t> NokiaPermissionService::declaredPermissionsFromManifest(const std::string& rawManifest) {
    if (rawManifest.empty()) return {};
    const std::string unfolded = unfoldManifest(rawManifest);

    std::vector<int32_t> result;
    std::unordered_set<int32_t> seen;

    size_t lineStart = 0;
    while (lineStart <= unfolded.size()) {
        size_t lineEnd = unfolded.find('\n', lineStart);
        if (lineEnd == std::string::npos) lineEnd = unfolded.size();
        std::string line = unfolded.substr(lineStart, lineEnd - lineStart);
        if (!line.empty() && line.back() == '\r') line.pop_back();

        const size_t colon = line.find(':');
        if (colon != std::string::npos && colon > 0) {
            const std::string key = toLowerTrim(line.substr(0, colon));
            if (key == "midlet-permissions" || key == "midlet-permissions-opt") {
                const std::string val = line.substr(colon + 1);
                size_t pStart = 0;
                while (pStart <= val.size()) {
                    size_t comma = val.find(',', pStart);
                    if (comma == std::string::npos) comma = val.size();
                    const std::string token = toLowerTrim(val.substr(pStart, comma - pStart));
                    if (!token.empty()) {
                        const int32_t mapped = mapMidpPermissionToken(token);
                        if (mapped >= 0 && seen.insert(mapped).second) {
                            result.push_back(mapped);
                        }
                    }
                    if (comma == val.size()) break;
                    pStart = comma + 1;
                }
            }
        }
        if (lineEnd == unfolded.size()) break;
        lineStart = lineEnd + 1;
    }
    return result;
}

void NokiaPermissionService::setSessionGrant(const std::string& appId, int32_t permId, bool granted) {
    if (appId.empty() || permId < 0) return;
    if (granted) {
        sessionAllowed_.insert({appId, permId});
    } else {
        sessionAllowed_.erase({appId, permId});
    }
}

bool NokiaPermissionService::hasSessionGrant(const std::string& appId, int32_t permId) const {
    if (appId.empty() || permId < 0) return false;
    return sessionAllowed_.find({appId, permId}) != sessionAllowed_.end();
}

void NokiaPermissionService::clearSessionForApp(const std::string& appId) {
    for (auto it = sessionAllowed_.begin(); it != sessionAllowed_.end(); ) {
        if (it->first == appId) {
            it = sessionAllowed_.erase(it);
        } else {
            ++it;
        }
    }
}

void NokiaPermissionService::clearAllSessions() {
    sessionAllowed_.clear();
}

} // namespace nokia
