#include "NokiaRadioService.hpp"
#include <algorithm>
#include <cctype>

namespace nokia {

namespace {
bool startsWithIgnoreCase(const std::string& s, const std::string& prefix) {
    if (s.size() < prefix.size()) return false;
    for (size_t i = 0; i < prefix.size(); ++i) {
        if (std::tolower(static_cast<unsigned char>(s[i])) !=
            std::tolower(static_cast<unsigned char>(prefix[i]))) {
            return false;
        }
    }
    return true;
}

std::string trimAscii(const std::string& s) {
    size_t start = 0;
    while (start < s.size() && std::isspace(static_cast<unsigned char>(s[start]))) {
        ++start;
    }
    size_t end = s.size();
    while (end > start && std::isspace(static_cast<unsigned char>(s[end - 1]))) {
        --end;
    }
    return s.substr(start, end - start);
}

bool isUnreservedUrlChar(unsigned char c) noexcept {
    return std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~';
}
} // namespace

void NokiaRadioService::setStations(const std::vector<NokiaRadioStation>& stations) {
    std::string previousId;
    if (!stations_.empty() && currentIndex_ >= 0 &&
        static_cast<size_t>(currentIndex_) < stations_.size()) {
        previousId = stations_[static_cast<size_t>(currentIndex_)].id;
    }

    stations_.clear();
    stations_.reserve(stations.size());
    for (const auto& st : stations) {
        if (!isValidStreamUrl(st.streamUrl, true)) continue;
        NokiaRadioStation clean;
        clean.id = st.id.empty() ? st.streamUrl : st.id;
        clean.name = sanitizeDisplayText(st.name, 48);
        if (clean.name.empty()) clean.name = "Live Station";
        clean.country = sanitizeDisplayText(st.country, 24);
        clean.codec = sanitizeDisplayText(st.codec, 12);
        clean.streamUrl = trimAscii(st.streamUrl);
        clean.bitrateKbps = std::max<int32_t>(0, st.bitrateKbps);
        stations_.push_back(std::move(clean));
    }

    if (stations_.empty()) {
        currentIndex_ = 0;
        return;
    }
    int32_t matched = -1;
    if (!previousId.empty()) {
        for (size_t i = 0; i < stations_.size(); ++i) {
            if (stations_[i].id == previousId) {
                matched = static_cast<int32_t>(i);
                break;
            }
        }
    }
    if (matched >= 0) {
        currentIndex_ = matched;
    } else if (currentIndex_ < 0 || static_cast<size_t>(currentIndex_) >= stations_.size()) {
        currentIndex_ = 0;
    }
}

void NokiaRadioService::clearStations() {
    stations_.clear();
    currentIndex_ = 0;
    playState_ = RadioPlayState::STOPPED;
    lastError_.clear();
}

std::vector<NokiaRadioStation> NokiaRadioService::stations() const {
    return stations_;
}

int32_t NokiaRadioService::stationCount() const noexcept {
    return static_cast<int32_t>(stations_.size());
}

int32_t NokiaRadioService::currentIndex() const noexcept {
    return stations_.empty() ? 0 : currentIndex_;
}

bool NokiaRadioService::hasCurrentStation() const noexcept {
    return !stations_.empty() && currentIndex_ >= 0 &&
           static_cast<size_t>(currentIndex_) < stations_.size();
}

NokiaRadioStation NokiaRadioService::currentStation() const {
    if (!hasCurrentStation()) return {};
    return stations_[static_cast<size_t>(currentIndex_)];
}

int32_t NokiaRadioService::selectStation(int32_t index) {
    if (stations_.empty()) {
        currentIndex_ = 0;
        return 0;
    }
    const int32_t count = static_cast<int32_t>(stations_.size());
    currentIndex_ = std::clamp(index, 0, count - 1);
    return currentIndex_;
}

int32_t NokiaRadioService::stepStation(int32_t delta) {
    if (stations_.empty()) {
        currentIndex_ = 0;
        return 0;
    }
    const int32_t count = static_cast<int32_t>(stations_.size());
    int32_t next = (currentIndex_ + delta) % count;
    if (next < 0) next += count;
    currentIndex_ = next;
    return currentIndex_;
}

void NokiaRadioService::setPlayState(RadioPlayState state) {
    playState_ = state;
    if (state != RadioPlayState::ERROR) {
        lastError_.clear();
    }
}

RadioPlayState NokiaRadioService::playState() const noexcept {
    return playState_;
}

void NokiaRadioService::setLastError(const std::string& error) {
    lastError_ = sanitizeDisplayText(error, 72);
    if (!lastError_.empty()) {
        playState_ = RadioPlayState::ERROR;
    }
}

std::string NokiaRadioService::lastError() const {
    return lastError_;
}

void NokiaRadioService::setLoudspeaker(bool enabled) {
    loudspeaker_ = enabled;
}

bool NokiaRadioService::isLoudspeaker() const noexcept {
    return loudspeaker_;
}

void NokiaRadioService::setTunerMode(RadioTunerMode mode) {
    tunerMode_ = mode;
}

RadioTunerMode NokiaRadioService::tunerMode() const noexcept {
    return tunerMode_;
}

int32_t NokiaRadioService::setHwFreqKhz(int32_t freqKhz) {
    const int32_t clamped = std::clamp(freqKhz, kMinFmFreqKhz, kMaxFmFreqKhz);
    // Snap cleanly to 100 kHz S40 FM channel grid
    const int32_t steps = (clamped - kMinFmFreqKhz + (kFmStepKhz / 2)) / kFmStepKhz;
    hwFreqKhz_ = std::clamp(kMinFmFreqKhz + steps * kFmStepKhz, kMinFmFreqKhz, kMaxFmFreqKhz);
    return hwFreqKhz_;
}

int32_t NokiaRadioService::hwFreqKhz() const noexcept {
    return hwFreqKhz_;
}

int32_t NokiaRadioService::stepHwFreq(int32_t deltaSteps) {
    const int32_t totalSteps = ((kMaxFmFreqKhz - kMinFmFreqKhz) / kFmStepKhz) + 1;
    const int32_t curStep = (hwFreqKhz_ - kMinFmFreqKhz) / kFmStepKhz;
    int32_t nextStep = (curStep + deltaSteps) % totalSteps;
    if (nextStep < 0) nextStep += totalSteps;
    hwFreqKhz_ = kMinFmFreqKhz + nextStep * kFmStepKhz;
    return hwFreqKhz_;
}

void NokiaRadioService::setHwPlaying(bool playing) {
    hwPlaying_ = playing;
}

bool NokiaRadioService::isHwPlaying() const noexcept {
    return hwPlaying_;
}

void NokiaRadioService::setHwSignalRssi(int32_t rssi) {
    hwSignalRssi_ = std::clamp(rssi, 0, 100);
}

int32_t NokiaRadioService::hwSignalRssi() const noexcept {
    return hwSignalRssi_;
}

std::string NokiaRadioService::formatFreqMhz(int32_t freqKhz) {
    const int32_t clamped = std::clamp(freqKhz, kMinFmFreqKhz, kMaxFmFreqKhz);
    const int32_t mhz = clamped / 1000;
    const int32_t tenth = (clamped % 1000) / 100;
    return std::to_string(mhz) + "." + std::to_string(tenth) + " MHz";
}

bool NokiaRadioService::isValidStreamUrl(const std::string& url, bool requireHttps) {
    const std::string trimmed = trimAscii(url);
    if (trimmed.size() < 10 || trimmed.size() > 1024) return false;
    for (unsigned char ch : trimmed) {
        if (ch <= 0x20 || ch == 0x7F) return false;
    }
    const bool isHttps = startsWithIgnoreCase(trimmed, "https://");
    const bool isHttp = startsWithIgnoreCase(trimmed, "http://");
    if (!isHttps && !(isHttp && !requireHttps)) return false;

    const size_t schemeEnd = isHttps ? 8 : 7;
    const size_t authEnd = trimmed.find_first_of("/?#", schemeEnd);
    const std::string authority = (authEnd == std::string::npos)
        ? trimmed.substr(schemeEnd)
        : trimmed.substr(schemeEnd, authEnd - schemeEnd);
    if (authority.empty() || authority.find('@') != std::string::npos) return false;

    const size_t colonPos = authority.find(':');
    std::string host = authority;
    if (colonPos != std::string::npos) {
        if (authority.find(':', colonPos + 1) != std::string::npos) return false;
        const std::string portStr = authority.substr(colonPos + 1);
        if (portStr.empty()) return false;
        for (unsigned char ch : portStr) {
            if (!std::isdigit(ch)) return false;
        }
        host = authority.substr(0, colonPos);
    }
    if (host.empty() || host.front() == '.' || host.back() == '.') return false;
    if (host.find('.') == std::string::npos && host != "localhost") return false;
    return true;
}

std::string NokiaRadioService::sanitizeDisplayText(const std::string& raw, size_t maxLen) {
    std::string out;
    out.reserve(std::min(raw.size(), maxLen));
    bool prevSpace = true;
    for (unsigned char ch : raw) {
        if (ch < 0x20 || ch == 0x7F) {
            if (!prevSpace && !out.empty()) {
                out.push_back(' ');
                prevSpace = true;
            }
            continue;
        }
        if (ch == ' ' && prevSpace) continue;
        out.push_back(static_cast<char>(ch));
        prevSpace = (ch == ' ');
        if (out.size() >= maxLen) break;
    }
    while (!out.empty() && out.back() == ' ') out.pop_back();
    return out;
}

std::string NokiaRadioService::percentEncode(const std::string& raw) {
    static constexpr char kHex[] = "0123456789ABCDEF";
    std::string out;
    out.reserve(raw.size() * 3);
    for (unsigned char ch : raw) {
        if (isUnreservedUrlChar(ch)) {
            out.push_back(static_cast<char>(ch));
        } else {
            out.push_back('%');
            out.push_back(kHex[(ch >> 4) & 0x0F]);
            out.push_back(kHex[ch & 0x0F]);
        }
    }
    return out;
}

std::string NokiaRadioService::buildApiSearchUrl(
    const std::string& host,
    const std::string& countryCode,
    const std::string& query,
    int32_t limit
) {
    std::string base = trimAscii(host);
    if (base.empty() || !startsWithIgnoreCase(base, "https://")) {
        base = kPrimaryApiHost;
    }
    while (!base.empty() && base.back() == '/') {
        base.pop_back();
    }
    const int32_t safeLimit = std::clamp(limit, 5, 50);
    std::string url = base + "/json/stations/search?hidebroken=true&is_https=true&order=clickcount&reverse=true&limit=" +
        std::to_string(safeLimit);

    const std::string cc = trimAscii(countryCode);
    if (!cc.empty()) {
        url += "&countrycode=" + percentEncode(cc);
    }
    const std::string q = trimAscii(query);
    if (!q.empty()) {
        url += "&name=" + percentEncode(q);
    }
    return url;
}

} // namespace nokia
