#include "NokiaMailService.hpp"

#include <algorithm>
#include <cctype>
#include <sstream>
#include <string_view>

namespace nokia {

namespace {
std::string trimAscii(std::string_view input) {
    size_t start = 0;
    while (start < input.size() && std::isspace(static_cast<unsigned char>(input[start]))) {
        ++start;
    }
    size_t end = input.size();
    while (end > start && std::isspace(static_cast<unsigned char>(input[end - 1]))) {
        --end;
    }
    return std::string(input.substr(start, end - start));
}

bool containsCtlOrCrlf(std::string_view s) {
    for (unsigned char c : s) {
        if (c < 0x20 || c == 0x7F) return true;
    }
    return false;
}

bool isValidDomainLabelChar(unsigned char c) {
    return std::isalnum(c) || c == '-';
}

bool isValidDomainName(std::string_view domain) {
    if (domain.empty() || domain.size() > 253) return false;
    if (domain.front() == '.' || domain.back() == '.') return false;
    bool hasDot = false;
    size_t labelLen = 0;
    char prev = '\0';
    for (size_t i = 0; i < domain.size(); ++i) {
        const char ch = domain[i];
        const unsigned char uch = static_cast<unsigned char>(ch);
        if (ch == '.') {
            if (labelLen == 0 || prev == '-') return false;
            hasDot = true;
            labelLen = 0;
        } else {
            if (!isValidDomainLabelChar(uch)) return false;
            if (labelLen == 0 && ch == '-') return false;
            ++labelLen;
            if (labelLen > 63) return false;
        }
        prev = ch;
    }
    if (labelLen == 0 || prev == '-') return false;
    if (!hasDot) return false;
    // Reject all-numeric TLD
    const size_t lastDot = domain.rfind('.');
    if (lastDot == std::string_view::npos || lastDot + 2 >= domain.size()) return false;
    bool anyAlpha = false;
    for (size_t i = lastDot + 1; i < domain.size(); ++i) {
        if (std::isalpha(static_cast<unsigned char>(domain[i]))) {
            anyAlpha = true;
            break;
        }
    }
    return anyAlpha;
}

bool isValidIpv4Address(std::string_view s) noexcept {
    if (s.empty() || s.size() > 15) return false;
    int parts = 0;
    int val = 0;
    int digits = 0;
    for (size_t i = 0; i <= s.size(); ++i) {
        if (i == s.size() || s[i] == '.') {
            if (digits == 0 || val > 255) return false;
            ++parts;
            val = 0;
            digits = 0;
        } else {
            const unsigned char ch = static_cast<unsigned char>(s[i]);
            if (!std::isdigit(ch)) return false;
            val = val * 10 + (s[i] - '0');
            ++digits;
            if (digits > 3 || val > 255) return false;
        }
    }
    return parts == 4;
}

bool isValidIpv6Address(std::string_view inner) noexcept {
    if (inner.empty() || inner.size() > 45) return false;
    const size_t dbl = inner.find("::");
    if (dbl != std::string_view::npos && inner.find("::", dbl + 2) != std::string_view::npos) {
        return false; // At most one "::" compression
    }

    auto countGroups = [](std::string_view part, bool allowTrailingIpv4, int& outGroups) noexcept -> bool {
        outGroups = 0;
        if (part.empty()) return true;
        if (part.front() == ':' || part.back() == ':') return false;
        size_t pos = 0;
        while (pos < part.size()) {
            size_t next = part.find(':', pos);
            if (next == std::string_view::npos) next = part.size();
            const std::string_view tok = part.substr(pos, next - pos);
            if (tok.empty()) return false;
            if (tok.find('.') != std::string_view::npos) {
                if (!allowTrailingIpv4 || next != part.size()) return false;
                if (!isValidIpv4Address(tok)) return false;
                outGroups += 2;
            } else {
                if (tok.size() > 4) return false;
                for (unsigned char c : tok) {
                    if (!std::isxdigit(c)) return false;
                }
                ++outGroups;
            }
            if (next == part.size()) break;
            pos = next + 1;
        }
        return true;
    };

    if (dbl == std::string_view::npos) {
        int groups = 0;
        return countGroups(inner, true, groups) && groups == 8;
    }
    const std::string_view left = inner.substr(0, dbl);
    const std::string_view right = inner.substr(dbl + 2);
    int leftGroups = 0;
    int rightGroups = 0;
    if (!countGroups(left, false, leftGroups)) return false;
    if (!countGroups(right, true, rightGroups)) return false;
    return (leftGroups + rightGroups) < 8;
}

bool hasNonAscii(std::string_view s) noexcept {
    for (unsigned char c : s) {
        if (c >= 0x80) return true;
    }
    return false;
}

std::string encodeBase64(std::string_view input) {
    static constexpr char kTable[] =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    std::string out;
    out.reserve(((input.size() + 2) / 3) * 4);
    for (size_t i = 0; i < input.size(); i += 3) {
        const uint32_t b0 = static_cast<unsigned char>(input[i]);
        const bool has1 = (i + 1 < input.size());
        const bool has2 = (i + 2 < input.size());
        const uint32_t b1 = has1 ? static_cast<unsigned char>(input[i + 1]) : 0u;
        const uint32_t b2 = has2 ? static_cast<unsigned char>(input[i + 2]) : 0u;
        const uint32_t triple = (b0 << 16) | (b1 << 8) | b2;
        out.push_back(kTable[(triple >> 18) & 0x3Fu]);
        out.push_back(kTable[(triple >> 12) & 0x3Fu]);
        out.push_back(has1 ? kTable[(triple >> 6) & 0x3Fu] : '=');
        out.push_back(has2 ? kTable[triple & 0x3Fu] : '=');
    }
    return out;
}

std::string encodeRfc2047IfNeeded(std::string_view cleanValue) {
    if (!hasNonAscii(cleanValue)) {
        return std::string(cleanValue);
    }
    return "=?UTF-8?B?" + encodeBase64(cleanValue) + "?=";
}
} // namespace

NokiaMailService::NokiaMailService(NokiaMailAppMode defaultMode) : mode_(defaultMode) {}

void NokiaMailService::setSmtpConfig(const NokiaSmtpConfig& cfg) {
    config_ = cfg;
    config_.senderEmail = trimAscii(config_.senderEmail);
    config_.senderName = sanitizeHeaderValue(trimAscii(config_.senderName));
    config_.smtpHost = trimAscii(config_.smtpHost);
    config_.username = sanitizeHeaderValue(trimAscii(config_.username));
    if (config_.smtpPort <= 0 || config_.smtpPort > 65535) {
        config_.smtpPort = defaultPortForSecurity(config_.security);
    }
}

bool NokiaMailService::isConfigured() const {
    return isValidSmtpConfig(config_);
}

int32_t NokiaMailService::defaultPortForSecurity(NokiaSmtpSecurity security) noexcept {
    switch (security) {
        case NOKIA_SMTP_SEC_SSL_TLS: return kDefaultPortSslTls;
        case NOKIA_SMTP_SEC_NONE: return kDefaultPortPlain;
        case NOKIA_SMTP_SEC_STARTTLS:
        default: return kDefaultPortStartTls;
    }
}

std::string NokiaMailService::securityLabel(NokiaSmtpSecurity security) noexcept {
    switch (security) {
        case NOKIA_SMTP_SEC_SSL_TLS: return "SSL/TLS";
        case NOKIA_SMTP_SEC_NONE: return "None";
        case NOKIA_SMTP_SEC_STARTTLS:
        default: return "STARTTLS";
    }
}

std::string NokiaMailService::extractDomain(const std::string& email) {
    const std::string trimmed = trimAscii(email);
    const size_t atPos = trimmed.find('@');
    if (atPos == std::string::npos || atPos + 1 >= trimmed.size()) return {};
    return trimmed.substr(atPos + 1);
}

bool NokiaMailService::isValidEmailAddress(const std::string& email) {
    const std::string s = trimAscii(email);
    if (s.empty() || s.size() > 254) return false;
    if (containsCtlOrCrlf(s)) return false;

    const size_t atPos = s.find('@');
    if (atPos == std::string::npos || atPos == 0 || atPos + 1 >= s.size()) return false;
    if (s.find('@', atPos + 1) != std::string::npos) return false;

    const std::string_view local = std::string_view(s).substr(0, atPos);
    const std::string_view domain = std::string_view(s).substr(atPos + 1);
    if (local.empty() || local.size() > 64) return false;
    if (local.front() == '.' || local.back() == '.') return false;

    bool prevDot = false;
    for (unsigned char c : local) {
        if (std::isspace(c) || c == '<' || c == '>' || c == ',' || c == ';' ||
            c == ':' || c == '\\' || c == '"' || c == '(' || c == ')') {
            return false;
        }
        if (c == '.') {
            if (prevDot) return false;
            prevDot = true;
        } else {
            prevDot = false;
        }
    }

    return isValidDomainName(domain);
}

bool NokiaMailService::isValidSmtpHost(const std::string& host) {
    const std::string s = trimAscii(host);
    if (s.empty() || s.size() > 253) return false;
    if (containsCtlOrCrlf(s)) return false;
    if (s.find("://") != std::string::npos) return false;
    for (unsigned char c : s) {
        if (std::isspace(c) || c == '/' || c == '?' || c == '#' || c == '@') {
            return false;
        }
    }
    if (s.front() == '[' && s.back() == ']' && s.size() > 3) {
        const std::string_view inner = std::string_view(s).substr(1, s.size() - 2);
        return isValidIpv6Address(inner);
    }
    if (isValidIpv4Address(s)) {
        return true;
    }
    return isValidDomainName(s);
}

bool NokiaMailService::isValidSmtpConfig(const NokiaSmtpConfig& cfg) {
    if (!isValidEmailAddress(cfg.senderEmail)) return false;
    if (!isValidSmtpHost(cfg.smtpHost)) return false;
    if (cfg.smtpPort < 1 || cfg.smtpPort > 65535) return false;
    if (containsCtlOrCrlf(cfg.senderName)) return false;
    if (containsCtlOrCrlf(cfg.username)) return false;
    return true;
}

std::string NokiaMailService::sanitizeHeaderValue(const std::string& raw) {
    std::string out;
    out.reserve(raw.size());
    for (unsigned char c : raw) {
        if (c < 0x20 || c == 0x7F) {
            out.push_back(' ');
        } else {
            out.push_back(static_cast<char>(c));
        }
    }
    return out;
}

std::string NokiaMailService::dotStuffBody(const std::string& rawBody) {
    std::string out;
    out.reserve(rawBody.size() + 32);
    bool atLineStart = true;
    for (size_t i = 0; i < rawBody.size(); ++i) {
        const char ch = rawBody[i];
        if (ch == '\r') {
            if (i + 1 < rawBody.size() && rawBody[i + 1] == '\n') {
                ++i;
            }
            out.append("\r\n");
            atLineStart = true;
            continue;
        }
        if (ch == '\n') {
            out.append("\r\n");
            atLineStart = true;
            continue;
        }
        if (atLineStart && ch == '.') {
            out.push_back('.');
        }
        out.push_back(ch);
        atLineStart = false;
    }
    return out;
}

std::string NokiaMailService::buildRfc5322Message(
    const std::string& fromEmail,
    const std::string& fromName,
    const std::string& toEmail,
    const std::string& subject,
    const std::string& body,
    const std::string& dateRfc2822
) {
    const std::string safeFromEmail = sanitizeHeaderValue(trimAscii(fromEmail));
    const std::string safeFromName = sanitizeHeaderValue(trimAscii(fromName));
    const std::string safeTo = sanitizeHeaderValue(trimAscii(toEmail));
    const std::string safeSubject = encodeRfc2047IfNeeded(sanitizeHeaderValue(trimAscii(subject)));
    const std::string safeDate = sanitizeHeaderValue(trimAscii(dateRfc2822));

    std::ostringstream os;
    if (!safeFromName.empty()) {
        if (hasNonAscii(safeFromName)) {
            os << "From: " << encodeRfc2047IfNeeded(safeFromName) << " <" << safeFromEmail << ">\r\n";
        } else {
            std::string escapedName;
            escapedName.reserve(safeFromName.size());
            for (char c : safeFromName) {
                if (c == '"' || c == '\\') escapedName.push_back('\\');
                escapedName.push_back(c);
            }
            os << "From: \"" << escapedName << "\" <" << safeFromEmail << ">\r\n";
        }
    } else {
        os << "From: <" << safeFromEmail << ">\r\n";
    }
    os << "To: <" << safeTo << ">\r\n";
    os << "Subject: " << safeSubject << "\r\n";
    if (!safeDate.empty()) {
        os << "Date: " << safeDate << "\r\n";
    }
    os << "MIME-Version: 1.0\r\n";
    os << "Content-Type: text/plain; charset=UTF-8\r\n";
    os << "Content-Transfer-Encoding: 8bit\r\n";
    os << "\r\n";
    os << dotStuffBody(body);
    return os.str();
}

int32_t NokiaMailService::parseSmtpReplyCode(const std::string& line) {
    if (line.size() < 3) return -1;
    if (!std::isdigit(static_cast<unsigned char>(line[0])) ||
        !std::isdigit(static_cast<unsigned char>(line[1])) ||
        !std::isdigit(static_cast<unsigned char>(line[2]))) {
        return -1;
    }
    if (line.size() >= 4 && line[3] != ' ' && line[3] != '-') {
        return -1;
    }
    return (line[0] - '0') * 100 + (line[1] - '0') * 10 + (line[2] - '0');
}

bool NokiaMailService::isSmtpMultiLineContinuation(const std::string& line) {
    return parseSmtpReplyCode(line) >= 0 && line.size() >= 4 && line[3] == '-';
}

} // namespace nokia
