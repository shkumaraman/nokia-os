#include "NokiaProfileService.hpp"
#include <cctype>

namespace nokia {

std::string NokiaProfileService::normalizeProfileId(const std::string& rawId) {
    std::string out;
    out.reserve(rawId.size());
    for (unsigned char ch : rawId) {
        if (std::isspace(ch)) continue;
        out.push_back(static_cast<char>(std::tolower(ch)));
    }
    if (out == "silent" || out == "vibration" || out == "meeting" || out == "outdoor" || out == "pager") {
        return out;
    }
    return "general";
}

NokiaProfileDefaults NokiaProfileService::defaultsFor(const std::string& rawId) {
    const std::string id = normalizeProfileId(rawId);
    if (id == "silent") {
        return { "silent", "Silent", "Nokia Tune", "Silent", 0, false, "Silent", 0, false };
    }
    if (id == "vibration") {
        return { "vibration", "Vibration", "Nokia Tune", "Silent", 0, true, "Silent", 0, false };
    }
    if (id == "meeting") {
        return { "meeting", "Meeting", "Nokia Tune", "Beep once", 1, true, "Beep", 0, false };
    }
    if (id == "outdoor") {
        return { "outdoor", "Outdoor", "Nokia Tune", "Ringing", 5, true, "Message 1", 3, true };
    }
    if (id == "pager") {
        return { "pager", "Pager", "Nokia Tune", "Silent", 0, true, "Beep", 0, true };
    }
    return { "general", "General", "Nokia Tune", "Ringing", 3, true, "Message 1", 1, true };
}

} // namespace nokia
