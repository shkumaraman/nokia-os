#ifndef NOKIA_MAIL_SERVICE_HPP
#define NOKIA_MAIL_SERVICE_HPP

#include "../hal/nokia_hal.h"
#include <cstdint>
#include <string>

namespace nokia {

struct NokiaSmtpConfig {
    std::string senderEmail;
    std::string senderName;
    std::string smtpHost;
    int32_t smtpPort = 587;
    NokiaSmtpSecurity security = NOKIA_SMTP_SEC_STARTTLS;
    std::string username;
    std::string password;
};

/**
 * Pure C++20 Nokia S40 OS SMTP Email Service.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 * Shared across both Android APK host and Embedded Linux host so SMTP validation,
 * RFC 5322 formatting, CRLF header sanitization, dot-stuffing, and reply parsing
 * stay identical everywhere.
 */
class NokiaMailService {
public:
    static constexpr int32_t kDefaultPortStartTls = 587;
    static constexpr int32_t kDefaultPortSslTls = 465;
    static constexpr int32_t kDefaultPortPlain = 25;

    explicit NokiaMailService(NokiaMailAppMode defaultMode = NOKIA_MAIL_MODE_SMTP);

    [[nodiscard]] NokiaMailAppMode mode() const noexcept { return mode_; }
    void setMode(NokiaMailAppMode mode) noexcept { mode_ = mode; }

    void setSmtpConfig(const NokiaSmtpConfig& cfg);
    [[nodiscard]] const NokiaSmtpConfig& smtpConfig() const noexcept { return config_; }
    [[nodiscard]] bool isConfigured() const;

    [[nodiscard]] static int32_t defaultPortForSecurity(NokiaSmtpSecurity security) noexcept;
    [[nodiscard]] static std::string securityLabel(NokiaSmtpSecurity security) noexcept;
    [[nodiscard]] static std::string extractDomain(const std::string& email);
    [[nodiscard]] static bool isValidEmailAddress(const std::string& email);
    [[nodiscard]] static bool isValidSmtpHost(const std::string& host);
    [[nodiscard]] static bool isValidSmtpConfig(const NokiaSmtpConfig& cfg);
    [[nodiscard]] static std::string sanitizeHeaderValue(const std::string& raw);
    [[nodiscard]] static std::string dotStuffBody(const std::string& rawBody);
    [[nodiscard]] static std::string buildRfc5322Message(
        const std::string& fromEmail,
        const std::string& fromName,
        const std::string& toEmail,
        const std::string& subject,
        const std::string& body,
        const std::string& dateRfc2822
    );
    [[nodiscard]] static int32_t parseSmtpReplyCode(const std::string& line);
    [[nodiscard]] static bool isSmtpMultiLineContinuation(const std::string& line);

private:
    NokiaMailAppMode mode_ = NOKIA_MAIL_MODE_SMTP;
    NokiaSmtpConfig config_{};
};

} // namespace nokia

#endif // NOKIA_MAIL_SERVICE_HPP
