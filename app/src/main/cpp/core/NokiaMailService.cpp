#include "NokiaMailService.hpp"

#include <algorithm>
#include <array>
#include <cctype>
#include <sstream>
#include <string_view>

namespace nokia {

namespace {
std::string toLowerAscii(std::string_view input) {
    std::string out(input.size(), '\0');
    for (size_t i = 0; i < input.size(); ++i) {
        out[i] = static_cast<char>(std::tolower(static_cast<unsigned char>(input[i])));
    }
    return out;
}

std::string extractHttpsHost(const std::string& url) {
    const std::string lower = toLowerAscii(url);
    constexpr std::string_view kHttps = "https://";
    if (!lower.starts_with(kHttps)) {
        return {};
    }
    const size_t hostStart = kHttps.size();
    const size_t end = lower.find_first_of(":/?#", hostStart);
    if (end == std::string::npos) {
        return lower.substr(hostStart);
    }
    return lower.substr(hostStart, end - hostStart);
}

bool hostMatchesDomain(std::string_view host, std::string_view domain) {
    if (host == domain) return true;
    if (host.size() <= domain.size() + 1) return false;
    const size_t offset = host.size() - domain.size();
    return host[offset - 1] == '.' && host.substr(offset) == domain;
}
} // namespace

NokiaMailService::NokiaMailService(NokiaMailAppMode defaultMode) : mode_(defaultMode) {}

std::string NokiaMailService::inboxUrl() const {
    return kGmailInboxUrl;
}

std::string NokiaMailService::accountUrl() const {
    return kGoogleAccountUrl;
}

std::string NokiaMailService::percentEncode(const std::string& raw) {
    static constexpr char kHex[] = "0123456789ABCDEF";
    std::ostringstream out;
    for (unsigned char c : raw) {
        if (std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~') {
            out << static_cast<char>(c);
        } else {
            out << '%' << kHex[(c >> 4) & 0x0F] << kHex[c & 0x0F];
        }
    }
    return out.str();
}

std::string NokiaMailService::composeGmailUrl(
    const std::string& to,
    const std::string& subject,
    const std::string& body
) const {
    std::ostringstream os;
    os << kGmailComposeBaseUrl;
    if (!to.empty()) {
        os << "&to=" << percentEncode(to);
    }
    if (!subject.empty()) {
        os << "&su=" << percentEncode(subject);
    }
    if (!body.empty()) {
        os << "&body=" << percentEncode(body);
    }
    return os.str();
}

bool NokiaMailService::isTrustedGmailUrl(const std::string& url) {
    const std::string host = extractHttpsHost(url);
    if (host.empty()) return false;
    static constexpr std::array<std::string_view, 9> kTrustedHosts = {
        "mail.google.com",
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "gds.google.com",
        "ssl.gstatic.com",
        "www.google.com",
        "workspace.google.com",
        "support.google.com"
    };
    return std::any_of(kTrustedHosts.begin(), kTrustedHosts.end(), [&host](std::string_view domain) {
        return hostMatchesDomain(host, domain);
    });
}

bool NokiaMailService::isGoogleSignInUrl(const std::string& url) {
    const std::string host = extractHttpsHost(url);
    if (host.empty()) return false;
    return hostMatchesDomain(host, "accounts.google.com") ||
           hostMatchesDomain(host, "accounts.youtube.com") ||
           hostMatchesDomain(host, "gds.google.com");
}

bool NokiaMailService::isGmailComposeUrl(const std::string& url) {
    const std::string lower = toLowerAscii(url);
    const std::string host = extractHttpsHost(url);
    return hostMatchesDomain(host, "mail.google.com") &&
           (lower.find("view=cm") != std::string::npos ||
            lower.find("#compose") != std::string::npos ||
            lower.find("compose=") != std::string::npos);
}

bool NokiaMailService::hasGoogleSessionCookie(const std::string& rawCookieHeader) {
    if (rawCookieHeader.empty()) return false;
    static constexpr std::array<std::string_view, 7> kSessionKeys = {
        "SID=",
        "HSID=",
        "SSID=",
        "APISID=",
        "SAPISID=",
        "__Secure-1PSID=",
        "__Secure-3PSID="
    };
    size_t pos = 0;
    while (pos < rawCookieHeader.size()) {
        while (pos < rawCookieHeader.size() &&
               (rawCookieHeader[pos] == ' ' || rawCookieHeader[pos] == '\t' || rawCookieHeader[pos] == ';')) {
            ++pos;
        }
        if (pos >= rawCookieHeader.size()) break;
        const size_t nextSemi = rawCookieHeader.find(';', pos);
        const std::string_view part = (nextSemi == std::string::npos)
            ? std::string_view(rawCookieHeader).substr(pos)
            : std::string_view(rawCookieHeader).substr(pos, nextSemi - pos);
        for (std::string_view key : kSessionKeys) {
            if (part.starts_with(key) && part.size() > key.size()) {
                return true;
            }
        }
        if (nextSemi == std::string::npos) break;
        pos = nextSemi + 1;
    }
    return false;
}

} // namespace nokia
