#ifndef NOKIA_MAIL_SERVICE_HPP
#define NOKIA_MAIL_SERVICE_HPP

#include "../hal/nokia_hal.h"
#include <string>

namespace nokia {

/**
 * Pure C++20 Nokia S40 OS Mail / Gmail WebApp Service.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 * Shared across both Android APK WebView host and Embedded Linux Chromium/Browser host
 * so Google session cookies, compose URLs, and trusted-origin rules stay identical everywhere.
 */
class NokiaMailService {
public:
    static constexpr const char* kGmailInboxUrl = "https://mail.google.com/";
    static constexpr const char* kGoogleAccountUrl = "https://accounts.google.com/";
    static constexpr const char* kGmailComposeBaseUrl = "https://mail.google.com/mail/?view=cm&fs=1";

    explicit NokiaMailService(NokiaMailAppMode defaultMode = NOKIA_MAIL_MODE_GMAIL_WEB);

    [[nodiscard]] NokiaMailAppMode mode() const noexcept { return mode_; }
    void setMode(NokiaMailAppMode mode) noexcept { mode_ = mode; }

    [[nodiscard]] std::string inboxUrl() const;
    [[nodiscard]] std::string accountUrl() const;
    [[nodiscard]] std::string composeGmailUrl(
        const std::string& to,
        const std::string& subject,
        const std::string& body
    ) const;

    [[nodiscard]] static bool isTrustedGmailUrl(const std::string& url);
    [[nodiscard]] static bool isGoogleSignInUrl(const std::string& url);
    [[nodiscard]] static bool isGmailComposeUrl(const std::string& url);
    [[nodiscard]] static bool hasGoogleSessionCookie(const std::string& rawCookieHeader);
    [[nodiscard]] static std::string percentEncode(const std::string& raw);

private:
    NokiaMailAppMode mode_ = NOKIA_MAIL_MODE_GMAIL_WEB;
};

} // namespace nokia

#endif // NOKIA_MAIL_SERVICE_HPP
