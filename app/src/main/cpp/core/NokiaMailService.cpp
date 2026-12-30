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
        bool hasColon = false;
        for (unsigned char c : inner) {
            if (c == ':') {
                hasColon = true;
            } else if (!std::isxdigit(c) && c != '.') {
                return false;
            }
        }
        return hasColon;
    }
    // Accept IPv4 dotted quad
    bool allDigitsOrDot = true;
    int dots = 0;
    for (unsigned char c : s) {
        if (c == '.') ++dots;
        else if (!std::isdigit(c)) {
            allDigitsOrDot = false;
            break;
        }
    }
    if (allDigitsOrDot && dots == 3) {
        int part = 0;
        int val = 0;
        bool hasDigit = false;
        for (size_t i = 0; i <= s.size(); ++i) {
            if (i == s.size() || s[i] == '.') {
                if (!hasDigit || val > 255) return false;
                ++part;
                val = 0;
                hasDigit = false;
            } else {
                val = val * 10 + (s[i] - '0');
                hasDigit = true;
            }
        }
        return part == 4;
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
        if (c == '\r' || c == '\n' || c == '\0') {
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
    std::string safeFromName = sanitizeHeaderValue(trimAscii(fromName));
    // Escape quotes/backslashes in display name
    std::string escapedName;
    escapedName.reserve(safeFromName.size());
    for (char c : safeFromName) {
        if (c == '"' || c == '\\') escapedName.push_back('\\');
        escapedName.push_back(c);
    }
    const std::string safeTo = sanitizeHeaderValue(trimAscii(toEmail));
    const std::string safeSubject = sanitizeHeaderValue(trimAscii(subject));
    const std::string safeDate = sanitizeHeaderValue(trimAscii(dateRfc2822));

    std::ostringstream os;
    if (!escapedName.empty()) {
        os << "From: \"" << escapedName << "\" <" << safeFromEmail << ">\r\n";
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
