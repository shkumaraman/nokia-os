#include "NokiaCalculatorService.hpp"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <limits>

namespace nokia {

double NokiaCalculatorService::evaluateBinary(double a, double b, const std::string& op) noexcept {
    if (op == "+") {
        return a + b;
    }
    if (op == "-" || op == "\xE2\x88\x92") { // "-" or UTF-8 U+2212 '−'
        return a - b;
    }
    if (op == "\xC3\x97" || op == "*") { // UTF-8 U+00D7 '×' or '*'
        return a * b;
    }
    if (op == "\xC3\xB7" || op == "/") { // UTF-8 U+00F7 '÷' or '/'
        if (b == 0.0) {
            return std::numeric_limits<double>::quiet_NaN();
        }
        return a / b;
    }
    if (op == "^") {
        return std::pow(a, b);
    }
    return b;
}

double NokiaCalculatorService::evaluateUnary(double value, const std::string& fn) noexcept {
    if (fn == "\xE2\x88\x9A") { // UTF-8 '√'
        return (value < 0.0) ? std::numeric_limits<double>::quiet_NaN() : std::sqrt(value);
    }
    if (fn == "x\xC2\xB2") { // UTF-8 'x²'
        return value * value;
    }
    if (fn == "1/x") {
        return (value == 0.0) ? std::numeric_limits<double>::quiet_NaN() : (1.0 / value);
    }
    if (fn == "+/\xE2\x88\x92" || fn == "+/-") {
        return (value == 0.0) ? 0.0 : -value;
    }
    return value;
}

double NokiaCalculatorService::evaluatePercent(
    double prev,
    bool hasPrev,
    const std::string& prevOp,
    double current
) noexcept {
    if (hasPrev && (prevOp == "+" || prevOp == "-" || prevOp == "\xE2\x88\x92")) {
        return prev * (current / 100.0);
    }
    return current / 100.0;
}

std::string NokiaCalculatorService::formatNumber(double value) {
    if (std::isnan(value) || std::isinf(value)) {
        return "Error";
    }
    const double clean = (value == 0.0) ? 0.0 : value;
    const double absVal = std::fabs(clean);
    char buf[64]{};
    if (absVal != 0.0 && (absVal >= 1e10 || absVal < 1e-6)) {
        std::snprintf(buf, sizeof(buf), "%.4e", clean);
        return std::string(buf);
    }
    const double maxSafeLong = 9.0e15;
    if (std::fmod(clean, 1.0) == 0.0 && absVal < maxSafeLong) {
        std::snprintf(buf, sizeof(buf), "%lld", static_cast<long long>(clean));
        return std::string(buf);
    }
    std::snprintf(buf, sizeof(buf), "%.8f", clean);
    std::string out(buf);
    while (!out.empty() && out.back() == '0') {
        out.pop_back();
    }
    if (!out.empty() && out.back() == '.') {
        out.pop_back();
    }
    if (out == "-0") {
        return "0";
    }
    return out;
}

} // namespace nokia
