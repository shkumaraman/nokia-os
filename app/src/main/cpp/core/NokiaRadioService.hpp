#ifndef NOKIA_RADIO_SERVICE_HPP
#define NOKIA_RADIO_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class RadioPlayState : int32_t {
    STOPPED = 0,
    BUFFERING = 1,
    PLAYING = 2,
    ERROR = 3
};

enum class RadioTunerMode : int32_t {
    ONLINE = 0,
    OFFLINE_HW = 1
};

struct NokiaRadioStation {
    std::string id;
    std::string name;
    std::string country;
    std::string codec;
    std::string streamUrl;
    int32_t bitrateKbps = 0;
};

/**
 * Pure C++20 Nokia S40 OS Radio Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 * Manages BOTH Online Live Internet Radio (HTTPS directory & stream URLs) and
 * Offline Hardware FM Radio (87.5 - 108.0 MHz V4L2/BroadcastRadio tuner HAL),
 * loudspeaker routing, presets, and strict stream URL validation.
 */
class NokiaRadioService {
public:
    static constexpr const char* kPrimaryApiHost = "https://de1.api.radio-browser.info";
    static constexpr int32_t kMinFmFreqKhz = 87500;
    static constexpr int32_t kMaxFmFreqKhz = 108000;
    static constexpr int32_t kDefaultFmFreqKhz = 98300;
    static constexpr int32_t kFmStepKhz = 100;

    void setStations(const std::vector<NokiaRadioStation>& stations);
    void clearStations();
    [[nodiscard]] std::vector<NokiaRadioStation> stations() const;
    [[nodiscard]] int32_t stationCount() const noexcept;
    [[nodiscard]] int32_t currentIndex() const noexcept;
    [[nodiscard]] bool hasCurrentStation() const noexcept;
    [[nodiscard]] NokiaRadioStation currentStation() const;

    int32_t selectStation(int32_t index);
    int32_t stepStation(int32_t delta);

    void setPlayState(RadioPlayState state);
    [[nodiscard]] RadioPlayState playState() const noexcept;
    void setLastError(const std::string& error);
    [[nodiscard]] std::string lastError() const;

    void setLoudspeaker(bool enabled);
    [[nodiscard]] bool isLoudspeaker() const noexcept;

    void setTunerMode(RadioTunerMode mode);
    [[nodiscard]] RadioTunerMode tunerMode() const noexcept;
    int32_t setHwFreqKhz(int32_t freqKhz);
    [[nodiscard]] int32_t hwFreqKhz() const noexcept;
    int32_t stepHwFreq(int32_t deltaSteps);
    void setHwPlaying(bool playing);
    [[nodiscard]] bool isHwPlaying() const noexcept;
    void setHwSignalRssi(int32_t rssi);
    [[nodiscard]] int32_t hwSignalRssi() const noexcept;
    [[nodiscard]] static std::string formatFreqMhz(int32_t freqKhz);

    [[nodiscard]] static bool isValidStreamUrl(const std::string& url, bool requireHttps = true);
    [[nodiscard]] static std::string sanitizeDisplayText(const std::string& raw, size_t maxLen = 48);
    [[nodiscard]] static std::string percentEncode(const std::string& raw);
    [[nodiscard]] static std::string buildApiSearchUrl(
        const std::string& host,
        const std::string& countryCode,
        const std::string& query,
        int32_t limit = 25
    );

private:
    std::vector<NokiaRadioStation> stations_{};
    int32_t currentIndex_ = 0;
    RadioPlayState playState_ = RadioPlayState::STOPPED;
    std::string lastError_{};
    bool loudspeaker_ = true;
    RadioTunerMode tunerMode_ = RadioTunerMode::ONLINE;
    int32_t hwFreqKhz_ = kDefaultFmFreqKhz;
    bool hwPlaying_ = false;
    int32_t hwSignalRssi_ = 0;
};

} // namespace nokia

#endif // NOKIA_RADIO_SERVICE_HPP
