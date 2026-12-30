#ifndef NOKIA_TELEPHONY_SERVICE_HPP
#define NOKIA_TELEPHONY_SERVICE_HPP

#include <cstdint>
#include <string>

namespace nokia {

enum class NokiaSimState : int32_t {
    READY = 0,
    ABSENT = 1,
    PIN_LOCKED = 2,
    PUK_LOCKED = 3,
    UNKNOWN = 4
};

enum class CallAuthResult : int32_t {
    ALLOW = 0,
    ALLOW_EMERGENCY = 1,
    ERR_EMPTY = 2,
    ERR_MMI_COMMAND = 3,
    ERR_FLIGHT_MODE = 4,
    ERR_PUK_LOCKED = 5,
    ERR_PIN_LOCKED = 6,
    ERR_NO_SIM = 7,
    ERR_BARRED_OUTGOING = 8,
    ERR_BARRED_INTERNATIONAL = 9,
    ERR_FIXED_DIALLING = 10
};

enum class MmiCommandType : int32_t {
    NONE = 0,
    SHOW_IMEI = 1,
    QUERY_DIVERT_ALL = 2,
    CANCEL_DIVERT_ALL = 3,
    CANCEL_ALL_DIVERTS = 4,
    QUERY_CALL_BARRING = 5,
    UNBLOCK_PIN_PUK = 6,
    CHANGE_PIN = 7,
    ACTIVATE_DIVERT_ALL = 8,
    USSD_CODE = 9
};

struct ParsedMmiCommand {
    MmiCommandType type = MmiCommandType::NONE;
    std::string arg1;
    std::string arg2;
    std::string arg3;
};

struct SmsSegmentMetrics {
    int32_t parts = 1;
    int32_t remainingInPart = 160;
    int32_t totalChars = 0;
    int32_t unitCount = 0;
    int32_t singlePartLimit = 160;
    int32_t multiPartLimit = 153;
    bool isUnicode = false;
};

/**
 * Pure C++20 Nokia S40 OS Telephony, SIM, MMI/USSD & SMS/MMS Core Service.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 */
class NokiaTelephonyService {
public:
    static constexpr int32_t kMmsMaxSizeKb = 300;

    [[nodiscard]] static std::string normalizePhoneNumber(const std::string& raw);
    [[nodiscard]] static bool isEmergencyNumber(const std::string& raw);
    [[nodiscard]] static std::string emergencyServiceLabel(const std::string& raw);
    [[nodiscard]] static bool isInternationalNumber(const std::string& raw);

    [[nodiscard]] static CallAuthResult evaluateCallPolicy(
        const std::string& rawNumber,
        bool flightMode,
        NokiaSimState simState,
        bool pukBlocked,
        bool barOutgoing,
        bool barInternational,
        bool fixedDialling,
        bool numberInContacts
    );

    [[nodiscard]] static ParsedMmiCommand parseMmiCommand(const std::string& raw);

    [[nodiscard]] static bool isGsm7TextUtf8(const std::string& utf8Text);
    [[nodiscard]] static SmsSegmentMetrics calculateSmsSegments(const std::string& utf8Text);
    [[nodiscard]] static int32_t estimateMmsSizeKb(
        const std::string& subjectUtf8,
        const std::string& bodyUtf8,
        int32_t attachmentSizeKb
    );
    [[nodiscard]] static std::string buildVCard21(
        const std::string& name,
        const std::string& phone,
        const std::string& phone2,
        const std::string& email
    );

    // In-call DTMF keypad tone buffer helpers (0-9, *, #, +, p, w)
    static constexpr size_t kMaxDtmfLength = 32;
    [[nodiscard]] static bool isValidDtmfChar(char ch) noexcept;
    [[nodiscard]] static std::string appendDtmfDigit(const std::string& currentBuffer, char ch);
    [[nodiscard]] static std::string backspaceDtmfDigit(const std::string& currentBuffer);
};

} // namespace nokia

#endif // NOKIA_TELEPHONY_SERVICE_HPP
