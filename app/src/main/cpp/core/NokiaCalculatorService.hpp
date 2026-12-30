#ifndef NOKIA_CALCULATOR_SERVICE_HPP
#define NOKIA_CALCULATOR_SERVICE_HPP

#include <string>

namespace nokia {

/**
 * Pure C++20 Nokia S40 OS Calculator Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 * Shared across both Android APK host and Embedded Linux runtime so binary/unary
 * arithmetic, percentage semantics, and LCD number formatting stay identical everywhere.
 */
class NokiaCalculatorService {
public:
    [[nodiscard]] static double evaluateBinary(double a, double b, const std::string& op) noexcept;
    [[nodiscard]] static double evaluateUnary(double value, const std::string& fn) noexcept;
    [[nodiscard]] static double evaluatePercent(
        double prev,
        bool hasPrev,
        const std::string& prevOp,
        double current
    ) noexcept;
    [[nodiscard]] static std::string formatNumber(double value);
};

} // namespace nokia

#endif // NOKIA_CALCULATOR_SERVICE_HPP
