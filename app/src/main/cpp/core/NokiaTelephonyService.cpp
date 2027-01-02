#include "NokiaTelephonyService.hpp"

#include <algorithm>
#include <cctype>
#include <vector>

namespace nokia {

namespace {

bool decodeNextUtf8(const std::string& s, size_t& idx, uint32_t& outCp) {
    if (idx >= s.size()) return false;
    const unsigned char b0 = static_cast<unsigned char>(s[idx]);
    if (b0 < 0x80u) {
        outCp = b0;
        idx += 1;
        return true;
    }
    if ((b0 & 0xE0u) == 0xC0u && idx + 1 < s.size()) {
        const unsigned char b1 = static_cast<unsigned char>(s[idx + 1]);
        if ((b1 & 0xC0u) == 0x80u) {
            outCp = ((b0 & 0x1Fu) << 6) | (b1 & 0x3Fu);
            idx += 2;
            return true;
        }
    }
    if ((b0 & 0xF0u) == 0xE0u && idx + 2 < s.size()) {
        const unsigned char b1 = static_cast<unsigned char>(s[idx + 1]);
        const unsigned char b2 = static_cast<unsigned char>(s[idx + 2]);
        if ((b1 & 0xC0u) == 0x80u && (b2 & 0xC0u) == 0x80u) {
            outCp = ((b0 & 0x0Fu) << 12) | ((b1 & 0x3Fu) << 6) | (b2 & 0x3Fu);
            idx += 3;
            return true;
        }
    }
    if ((b0 & 0xF8u) == 0xF0u && idx + 3 < s.size()) {
        const unsigned char b1 = static_cast<unsigned char>(s[idx + 1]);
        const unsigned char b2 = static_cast<unsigned char>(s[idx + 2]);
        const unsigned char b3 = static_cast<unsigned char>(s[idx + 3]);
        if ((b1 & 0xC0u) == 0x80u && (b2 & 0xC0u) == 0x80u && (b3 & 0xC0u) == 0x80u) {
            outCp = ((b0 & 0x07u) << 18) | ((b1 & 0x3Fu) << 12) | ((b2 & 0x3Fu) << 6) | (b3 & 0x3Fu);
            idx += 4;
            return true;
        }
    }
    outCp = 0xFFFDu;
    idx += 1;
    return true;
}

bool isGsmExtCodepoint(uint32_t cp) noexcept {
    switch (cp) {
        case '^':
        case '{':
        case '}':
        case '\\':
        case '[':
        case '~':
        case ']':
        case '|':
        case 0x20ACu: // €
            return true;
        default:
            return false;
    }
}

bool isGsmBasicCodepoint(uint32_t cp) noexcept {
    if (cp >= 0x20u && cp <= 0x7Eu) {
        switch (cp) {
            case '^':
            case '{':
            case '}':
            case '\\':
            case '[':
            case '~':
            case ']':
            case '|':
            case '`':
                return false;
            default:
                return true;
        }
    }
    switch (cp) {
        case '\n':
        case '\r':
        case 0x0040u: // @
        case 0x00A3u: // £
        case 0x0024u: // $
        case 0x00A5u: // ¥
        case 0x00E8u: // è
        case 0x00E9u: // é
        case 0x00F9u: // ù
        case 0x00ECu: // ì
        case 0x00F2u: // ò
        case 0x00C7u: // Ç
        case 0x00D8u: // Ø
        case 0x00F8u: // ø
        case 0x00C5u: // Å
        case 0x00E5u: // å
        case 0x0394u: // Δ
        case 0x005Fu: // _
        case 0x03A6u: // Φ
        case 0x0393u: // Γ
        case 0x039Bu: // Λ
        case 0x03A9u: // Ω
        case 0x03A0u: // Π
        case 0x03A8u: // Ψ
        case 0x03A3u: // Σ
        case 0x0398u: // Θ
        case 0x039Eu: // Ξ
        case 0x00C6u: // Æ
        case 0x00E6u: // æ
        case 0x00DFu: // ß
        case 0x00C9u: // É
        case 0x00C4u: // Ä
        case 0x00D6u: // Ö
        case 0x00D1u: // Ñ
        case 0x00DCu: // Ü
        case 0x00A7u: // §
        case 0x00BFu: // ¿
        case 0x00E4u: // ä
        case 0x00F6u: // ö
        case 0x00F1u: // ñ
        case 0x00FCu: // ü
        case 0x00E0u: // à
        case 0x00A1u: // ¡
            return true;
        default:
            return false;
    }
}

std::vector<std::string> splitByStar(const std::string& input) {
    std::vector<std::string> parts;
    size_t start = 0;
    while (start <= input.size()) {
        const size_t pos = input.find('*', start);
        if (pos == std::string::npos) {
            parts.push_back(input.substr(start));
            break;
        }
        parts.push_back(input.substr(start, pos - start));
        start = pos + 1;
    }
    return parts;
}

} // namespace

std::string NokiaTelephonyService::normalizePhoneNumber(const std::string& raw) {
    std::string out;
    out.reserve(raw.size());
    for (char c : raw) {
        if (!std::isspace(static_cast<unsigned char>(c))) {
            out.push_back(c);
        }
    }
    return out;
}

bool NokiaTelephonyService::isEmergencyNumber(const std::string& raw) {
    const std::string n = normalizePhoneNumber(raw);
    return n == "112" || n == "100" || n == "101" || n == "102" || n == "108" ||
           n == "1098" || n == "181" || n == "1091" || n == "1090" || n == "1930" ||
           n == "1070" || n == "1077" || n == "1078" || n == "1073" || n == "1033" ||
           n == "104" || n == "1097" || n == "139" || n == "1551" || n == "14416" ||
           n == "14567" || n == "911" || n == "999" || n == "08" || n == "110" ||
           n == "118" || n == "119";
}

std::string NokiaTelephonyService::emergencyServiceLabel(const std::string& raw) {
    const std::string n = normalizePhoneNumber(raw);
    if (n == "112") return "National Emergency";
    if (n == "100") return "Police";
    if (n == "101") return "Fire";
    if (n == "102") return "Ambulance";
    if (n == "108") return "Emergency Ambulance";
    if (n == "1098") return "Childline";
    if (n == "181" || n == "1091") return "Women Helpline";
    if (n == "1090") return "Women Powerline";
    if (n == "1930") return "Cyber Crime Helpline";
    if (n == "1070") return "State Disaster";
    if (n == "1077") return "District Disaster";
    if (n == "1078") return "NDMA Disaster";
    if (n == "1073") return "Road Accident";
    if (n == "1033") return "Highway Emergency";
    if (n == "104") return "Health Helpline";
    if (n == "1097") return "AIDS Helpline";
    if (n == "139") return "Railway Emergency";
    if (n == "1551") return "Kisan Call Centre";
    if (n == "14416") return "Tele-MANAS";
    if (n == "14567") return "Senior Citizen Helpline";
    if (isEmergencyNumber(n)) return "Emergency Call";
    return {};
}

bool NokiaTelephonyService::isInternationalNumber(const std::string& raw) {
    const std::string n = normalizePhoneNumber(raw);
    if (n.empty()) return false;
    return n[0] == '+' || (n.size() >= 2 && n[0] == '0' && n[1] == '0');
}

CallAuthResult NokiaTelephonyService::evaluateCallPolicy(
    const std::string& rawNumber,
    bool flightMode,
    NokiaSimState simState,
    bool pukBlocked,
    bool barOutgoing,
    bool barInternational,
    bool fixedDialling,
    bool numberInContacts
) {
    const std::string clean = normalizePhoneNumber(rawNumber);
    if (clean.empty()) return CallAuthResult::ERR_EMPTY;

    if (clean[0] == '*' || clean[0] == '#') {
        const auto mmi = parseMmiCommand(clean);
        if (mmi.type != MmiCommandType::NONE) {
            return CallAuthResult::ERR_MMI_COMMAND;
        }
    }

    const bool emergency = isEmergencyNumber(clean);
    if (emergency) {
        // Real Nokia S40 & TRAI/DoT: Emergency calls bypass Flight mode, No SIM, PIN/PUK, barring & FDN
        return CallAuthResult::ALLOW_EMERGENCY;
    }

    if (flightMode) return CallAuthResult::ERR_FLIGHT_MODE;

    if (pukBlocked || simState == NokiaSimState::PUK_LOCKED) {
        return CallAuthResult::ERR_PUK_LOCKED;
    }
    if (simState != NokiaSimState::READY) {
        return (simState == NokiaSimState::PIN_LOCKED)
            ? CallAuthResult::ERR_PIN_LOCKED
            : CallAuthResult::ERR_NO_SIM;
    }

    if (barOutgoing) {
        return CallAuthResult::ERR_BARRED_OUTGOING;
    }
    if (barInternational && isInternationalNumber(clean)) {
        return CallAuthResult::ERR_BARRED_INTERNATIONAL;
    }
    if (fixedDialling && !numberInContacts) {
        return CallAuthResult::ERR_FIXED_DIALLING;
    }
    return CallAuthResult::ALLOW;
}

ParsedMmiCommand NokiaTelephonyService::parseMmiCommand(const std::string& raw) {
    const std::string code = normalizePhoneNumber(raw);
    ParsedMmiCommand out;

    if (code == "*#06#") { out.type = MmiCommandType::SHOW_IMEI; return out; }
    if (code == "*#21#") { out.type = MmiCommandType::QUERY_DIVERT_ALL; return out; }
    if (code == "##21#") { out.type = MmiCommandType::CANCEL_DIVERT_ALL; return out; }
    if (code == "##002#") { out.type = MmiCommandType::CANCEL_ALL_DIVERTS; return out; }
    if (code == "*#33#") { out.type = MmiCommandType::QUERY_CALL_BARRING; return out; }

    if (code.size() > 6 && code.compare(0, 5, "**05*") == 0 && code.back() == '#') {
        const auto parts = splitByStar(code.substr(5, code.size() - 6));
        if (parts.size() == 3) {
            out.type = MmiCommandType::UNBLOCK_PIN_PUK;
            out.arg1 = parts[0];
            out.arg2 = parts[1];
            out.arg3 = parts[2];
            return out;
        }
    }
    if (code.size() > 6 && code.compare(0, 5, "**04*") == 0 && code.back() == '#') {
        const auto parts = splitByStar(code.substr(5, code.size() - 6));
        if (parts.size() == 3) {
            out.type = MmiCommandType::CHANGE_PIN;
            out.arg1 = parts[0];
            out.arg2 = parts[1];
            out.arg3 = parts[2];
            return out;
        }
    }
    if (code.size() > 6 && code.compare(0, 5, "**21*") == 0 && code.back() == '#') {
        const std::string target = normalizePhoneNumber(code.substr(5, code.size() - 6));
        if (!target.empty()) {
            out.type = MmiCommandType::ACTIVATE_DIVERT_ALL;
            out.arg1 = target;
            return out;
        }
    }
    if (code.size() >= 3 && code.size() <= 24 &&
        (code.front() == '*' || code.front() == '#') &&
        code.back() == '#') {
        out.type = MmiCommandType::USSD_CODE;
        out.arg1 = code;
        return out;
    }
    return out;
}

bool NokiaTelephonyService::isGsm7TextUtf8(const std::string& utf8Text) {
    size_t idx = 0;
    uint32_t cp = 0;
    while (decodeNextUtf8(utf8Text, idx, cp)) {
        if (!isGsmBasicCodepoint(cp) && !isGsmExtCodepoint(cp)) {
            return false;
        }
    }
    return true;
}

SmsSegmentMetrics NokiaTelephonyService::calculateSmsSegments(const std::string& utf8Text) {
    bool isGsm = true;
    int32_t gsmSeptets = 0;
    int32_t utf16Units = 0;

    size_t idx = 0;
    uint32_t cp = 0;
    while (decodeNextUtf8(utf8Text, idx, cp)) {
        if (cp > 0xFFFFu) {
            utf16Units += 2;
        } else {
            utf16Units += 1;
        }
        if (isGsmBasicCodepoint(cp)) {
            gsmSeptets += 1;
        } else if (isGsmExtCodepoint(cp)) {
            gsmSeptets += 2;
        } else {
            isGsm = false;
        }
    }

    const int32_t singleLimit = isGsm ? 160 : 70;
    const int32_t multiLimit = isGsm ? 153 : 67;
    const int32_t unitCount = isGsm ? gsmSeptets : utf16Units;

    SmsSegmentMetrics m{};
    m.singlePartLimit = singleLimit;
    m.multiPartLimit = multiLimit;
    m.totalChars = utf16Units;
    m.unitCount = unitCount;
    m.isUnicode = !isGsm;

    if (unitCount == 0) {
        m.parts = 1;
        m.remainingInPart = singleLimit;
    } else if (unitCount <= singleLimit) {
        m.parts = 1;
        m.remainingInPart = singleLimit - unitCount;
    } else {
        m.parts = ((unitCount - 1) / multiLimit) + 1;
        m.remainingInPart = (m.parts * multiLimit) - unitCount;
    }
    return m;
}

int32_t NokiaTelephonyService::estimateMmsSizeKb(
    const std::string& subjectUtf8,
    const std::string& bodyUtf8,
    int32_t attachmentSizeKb
) {
    const int64_t textBytes = static_cast<int64_t>(subjectUtf8.size()) + static_cast<int64_t>(bodyUtf8.size());
    const int32_t textKb = (textBytes == 0) ? 0 : std::max<int32_t>(1, static_cast<int32_t>((textBytes + 512 + 1023) / 1024));
    const int32_t attKb = std::max<int32_t>(0, attachmentSizeKb);
    return textKb + attKb;
}

std::string NokiaTelephonyService::buildVCard21(
    const std::string& name,
    const std::string& phone,
    const std::string& phone2,
    const std::string& email
) {
    auto stripNewlines = [](const std::string& raw) {
        std::string clean;
        clean.reserve(raw.size());
        for (char c : raw) {
            if (c != '\r' && c != '\n') clean.push_back(c);
        }
        return clean;
    };
    const std::string safeName = stripNewlines(name);
    const std::string safePhone = stripNewlines(phone);
    const std::string safePhone2 = stripNewlines(phone2);
    const std::string safeEmail = stripNewlines(email);

    std::string out;
    out += "BEGIN:VCARD\n";
    out += "VERSION:2.1\n";
    out += "FN:" + safeName + "\n";
    out += "TEL;CELL:" + safePhone + "\n";
    if (!safePhone2.empty()) {
        out += "TEL;WORK:" + safePhone2 + "\n";
    }
    if (!safeEmail.empty()) {
        out += "EMAIL:" + safeEmail + "\n";
    }
    out += "END:VCARD";
    return out;
}

bool NokiaTelephonyService::isValidDtmfChar(char ch) noexcept {
    if (ch >= '0' && ch <= '9') return true;
    return ch == '*' || ch == '#' || ch == '+' || ch == 'p' || ch == 'w';
}

std::string NokiaTelephonyService::appendDtmfDigit(const std::string& currentBuffer, char ch) {
    if (!isValidDtmfChar(ch)) return currentBuffer;
    if (currentBuffer.size() >= kMaxDtmfLength) return currentBuffer;
    return currentBuffer + ch;
}

std::string NokiaTelephonyService::backspaceDtmfDigit(const std::string& currentBuffer) {
    if (currentBuffer.empty()) return {};
    return currentBuffer.substr(0, currentBuffer.size() - 1);
}

} // namespace nokia
