#include "NokiaOsRuntime.hpp"

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <fstream>
#include <memory>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>

#include "NokiaCalculatorService.hpp"
#include "NokiaFbIcons.hpp"
#include "NokiaFramebufferRenderer.hpp"
#include "NokiaImageCodec.hpp"
#include "NokiaJvmCore.hpp"
#include "NokiaJvmInterpreter.hpp"
#include "NokiaOsCore.hpp"

namespace nokia {

namespace {

int32_t daysInMonthOrg(int32_t year, int32_t month0) noexcept {
    static constexpr int32_t kDays[12] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
    const int32_t m = std::clamp(month0, 0, 11);
    int32_t d = kDays[m];
    if (m == 1 && ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0))) {
        d = 29;
    }
    return d;
}

std::string formatIsoDate(int32_t year, int32_t month0, int32_t day) {
    char buf[20]{};
    std::snprintf(buf, sizeof(buf), "%04d-%02d-%02d", year, month0 + 1, day);
    return std::string(buf);
}

std::string monthYearTitle(int32_t year, int32_t month0) {
    static constexpr const char* kMonths[12] = {
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };
    return std::string(kMonths[std::clamp(month0, 0, 11)]) + " " + std::to_string(year);
}

std::string formatMmSsOrg(uint64_t ms) {
    const uint64_t sec = ms / 1000ULL;
    const uint64_t m = sec / 60ULL;
    const uint64_t s = sec % 60ULL;
    char buf[16]{};
    std::snprintf(buf, sizeof(buf), "%02llu:%02llu",
                  static_cast<unsigned long long>(m),
                  static_cast<unsigned long long>(s));
    return std::string(buf);
}

std::string formatSwMs(uint64_t ms) {
    const uint64_t tenths = (ms / 100ULL) % 10ULL;
    const uint64_t sec = (ms / 1000ULL) % 60ULL;
    const uint64_t min = ms / 60000ULL;
    char buf[24]{};
    std::snprintf(buf, sizeof(buf), "%02llu:%02llu.%llu",
                  static_cast<unsigned long long>(min),
                  static_cast<unsigned long long>(sec),
                  static_cast<unsigned long long>(tenths));
    return std::string(buf);
}

std::string formatAlarmTime12h(int32_t h24, int32_t m) {
    const int32_t hh = ((h24 % 24) + 24) % 24;
    const int32_t mm = std::clamp(m, 0, 59);
    const bool pm = (hh >= 12);
    int32_t h12 = hh % 12;
    if (h12 == 0) h12 = 12;
    char buf[16]{};
    std::snprintf(buf, sizeof(buf), "%02d:%02d %s", h12, mm, pm ? "PM" : "AM");
    return std::string(buf);
}

std::string formatAlarmTimeHm24(int32_t h24, int32_t m) {
    char buf[8]{};
    std::snprintf(buf, sizeof(buf), "%02d:%02d", ((h24 % 24) + 24) % 24, std::clamp(m, 0, 59));
    return std::string(buf);
}

void parseAlarmTimeHm24(const std::string& hm, int32_t& outH, int32_t& outM) {
    outH = 6;
    outM = 30;
    const size_t colon = hm.find(':');
    if (colon == std::string::npos) return;
    try {
        outH = std::clamp(std::stoi(hm.substr(0, colon)), 0, 23);
        outM = std::clamp(std::stoi(hm.substr(colon + 1)), 0, 59);
    } catch (...) {}
}

std::string alarmRepeatLabel(int32_t mask, bool repeatDaily) {
    if (repeatDaily || mask == 0x7F) return "Daily";
    if (mask == 0) return "Once";
    if (mask == 0x3E) return "Mon-Fri";
    if (mask == 0x41) return "Sat, Sun";
    static constexpr const char* kDays[7] = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    std::string out;
    for (int32_t i = 0; i < 7; ++i) {
        if ((mask & (1 << i)) != 0) {
            if (!out.empty()) out += ", ";
            out += kDays[i];
        }
    }
    return out.empty() ? "Once" : out;
}

int32_t nextAlarmRepeatMask(int32_t cur) {
    if (cur == 0) return 0x7F;     // Once -> Daily
    if (cur == 0x7F) return 0x3E;  // Daily -> Mon-Fri
    if (cur == 0x3E) return 0x41;  // Mon-Fri -> Sat, Sun
    return 0;                      // Sat, Sun -> Once
}

std::string nextAlarmSound(const std::string& cur) {
    static constexpr const char* kSounds[5] = {"Beep", "Nokia Tune", "Chime", "Ascending", "Beeps"};
    for (int32_t i = 0; i < 5; ++i) {
        if (cur == kSounds[i]) return kSounds[(i + 1) % 5];
    }
    return kSounds[0];
}

int32_t nextAlarmSnoozeMin(int32_t cur) {
    if (cur == 5) return 10;
    if (cur == 10) return 15;
    if (cur == 15) return 0;
    return 5;
}

struct WorldCityEntry {
    const char* name;
    int32_t offsetMin;
    int32_t mapXPermille; // 0..1000 equirectangular lon
    int32_t mapYPermille; // 0..1000 equirectangular lat
    const char* utcLabel;
};

static constexpr WorldCityEntry kWorldCities[10] = {
    {"New Delhi",     330,  714, 341, "UTC+5:30"},
    {"London",          0,  499, 214, "UTC+0"},
    {"New York",     -300,  294, 274, "UTC-5"},
    {"San Francisco",-480,  160, 290, "UTC-8"},
    {"Paris",          60,  506, 229, "UTC+1"},
    {"Cairo",         120,  587, 333, "UTC+2"},
    {"Dubai",         240,  654, 360, "UTC+4"},
    {"Singapore",     480,  788, 492, "UTC+8"},
    {"Tokyo",         540,  888, 302, "UTC+9"},
    {"Sydney",        600,  920, 688, "UTC+10"}
};
static constexpr int32_t kWorldCityCount = 10;

std::string formatWorldCityTime(int64_t epochMs, int32_t offsetMin, std::string& outDayDiff) {
    if (epochMs <= 0) {
        outDayDiff = "Today";
        return "12:00 PM";
    }
    const time_t rawSec = static_cast<time_t>(epochMs / 1000ULL);
    std::tm localTm{};
#if defined(_WIN32)
    localtime_s(&localTm, &rawSec);
#else
    localtime_r(&rawSec, &localTm);
#endif
    const time_t citySec = rawSec + static_cast<time_t>(offsetMin * 60);
    std::tm cityTm{};
#if defined(_WIN32)
    gmtime_s(&cityTm, &citySec);
#else
    gmtime_r(&citySec, &cityTm);
#endif
    const int32_t localDayKey = localTm.tm_year * 400 + localTm.tm_yday;
    const int32_t cityDayKey = cityTm.tm_year * 400 + cityTm.tm_yday;
    if (cityDayKey > localDayKey) outDayDiff = "Tomorrow";
    else if (cityDayKey < localDayKey) outDayDiff = "Yesterday";
    else outDayDiff = "Today";
    return formatAlarmTime12h(cityTm.tm_hour, cityTm.tm_min);
}

int32_t classifyJ2meGameKind(const DbJ2meApp& app) {
    const std::string& id = app.id;
    const std::string& nm = app.name;
    if (id.find("bounce") != std::string::npos || nm.find("Bounce") != std::string::npos) return 1;
    if (id.find("space") != std::string::npos || nm.find("Space") != std::string::npos) return 2;
    if (id.find("sudoku") != std::string::npos || nm.find("Sudoku") != std::string::npos) return 3;
    return 0; // Snake Classic / default canvas
}

void drawRectInBuf(
    std::vector<uint32_t>& buf,
    int32_t w,
    int32_t h,
    int32_t rx,
    int32_t ry,
    int32_t rw,
    int32_t rh,
    uint32_t argb
) {
    const uint32_t rgba = NokiaFramebufferRenderer::argbToRgba(argb);
    const int32_t x0 = std::max(0, rx);
    const int32_t y0 = std::max(0, ry);
    const int32_t x1 = std::min(w, rx + rw);
    const int32_t y1 = std::min(h, ry + rh);
    for (int32_t y = y0; y < y1; ++y) {
        for (int32_t x = x0; x < x1; ++x) {
            buf[static_cast<size_t>(y * w + x)] = rgba;
        }
    }
}

void renderJ2meFrameBuffer(
    std::vector<uint32_t>& frame,
    int32_t gameKind,
    int32_t px,
    int32_t py,
    int32_t tx,
    int32_t ty,
    int32_t tickCount,
    int32_t score
) {
    constexpr int32_t kW = 128;
    constexpr int32_t kH = 160;
    frame.assign(static_cast<size_t>(kW * kH), NokiaFramebufferRenderer::argbToRgba(0xFF0A1622u));

    if (gameKind == 0) {
        // Classic Nokia Snake LCD arena
        drawRectInBuf(frame, kW, kH, 0, 0, kW, kH, 0xFF9AC56Eu);
        drawRectInBuf(frame, kW, kH, 3, 18, kW - 6, kH - 22, 0xFF8AB55Eu);
        drawRectInBuf(frame, kW, kH, 3, 18, kW - 6, 2, 0xFF1F3310u);
        drawRectInBuf(frame, kW, kH, 3, kH - 4, kW - 6, 2, 0xFF1F3310u);
        drawRectInBuf(frame, kW, kH, 3, 18, 2, kH - 20, 0xFF1F3310u);
        drawRectInBuf(frame, kW, kH, kW - 5, 18, 2, kH - 20, 0xFF1F3310u);
        // Food
        drawRectInBuf(frame, kW, kH, 8 + tx * 7, 22 + ty * 7, 6, 6, 0xFFB91C1Cu);
        // Snake body
        for (int s = 0; s < 4; ++s) {
            const int sx = (px - s + 16) % 16;
            drawRectInBuf(frame, kW, kH, 8 + sx * 7, 22 + py * 7, 6, 6, s == 0 ? 0xFF112208u : 0xFF284414u);
        }
        // Score bar blocks
        const int blocks = std::min(12, score / 10 + 1);
        for (int b = 0; b < blocks; ++b) {
            drawRectInBuf(frame, kW, kH, 6 + b * 8, 6, 6, 6, 0xFF112208u);
        }
    } else if (gameKind == 1) {
        // Bounce red ball platformer
        drawRectInBuf(frame, kW, kH, 0, 0, kW, kH, 0xFF7DD3FCu);
        drawRectInBuf(frame, kW, kH, 0, 128, kW, 32, 0xFFB45309u);
        drawRectInBuf(frame, kW, kH, 24, 92, 42, 8, 0xFFDC2626u);
        drawRectInBuf(frame, kW, kH, 76, 68, 36, 8, 0xFFDC2626u);
        // Ring hoop
        drawRectInBuf(frame, kW, kH, 8 + tx * 6, 22 + ty * 5, 10, 18, 0xFFF59E0Bu);
        // Red ball
        drawRectInBuf(frame, kW, kH, 8 + px * 7, 22 + py * 6, 10, 10, 0xFFEF4444u);
        drawRectInBuf(frame, kW, kH, 10 + px * 7, 24 + py * 6, 3, 3, 0xFFFFFFFFu);
    } else if (gameKind == 2) {
        // Space Impact side-scrolling shooter
        drawRectInBuf(frame, kW, kH, 0, 0, kW, kH, 0xFF070D19u);
        for (int s = 0; s < 10; ++s) {
            const int sx = (s * 17 + tickCount * 5) % kW;
            const int sy = (s * 23 + 19) % kH;
            drawRectInBuf(frame, kW, kH, sx, sy, 2, 2, 0xFFE2E8F0u);
        }
        // Player ship
        drawRectInBuf(frame, kW, kH, 14, 24 + py * 6, 14, 8, 0xFF38BDF8u);
        drawRectInBuf(frame, kW, kH, 28, 27 + py * 6, 6, 2, 0xFFBAE6FDu);
        // Laser & alien
        drawRectInBuf(frame, kW, kH, 40 + (tickCount % 7) * 10, 27 + py * 6, 12, 2, 0xFFFACC15u);
        drawRectInBuf(frame, kW, kH, 16 + tx * 6, 24 + ty * 6, 12, 10, 0xFFF43F5Eu);
    } else {
        // Sudoku grid canvas
        drawRectInBuf(frame, kW, kH, 0, 0, kW, kH, 0xFFF8FAFCu);
        drawRectInBuf(frame, kW, kH, 10, 24, 108, 108, 0xFFFFFFFFu);
        for (int i = 0; i <= 9; ++i) {
            const bool bold = (i % 3 == 0);
            drawRectInBuf(frame, kW, kH, 10 + i * 12, 24, bold ? 2 : 1, 108, bold ? 0xFF0F172Au : 0xFF94A3B8u);
            drawRectInBuf(frame, kW, kH, 10, 24 + i * 12, 108, bold ? 2 : 1, bold ? 0xFF0F172Au : 0xFF94A3B8u);
        }
        const int cx = std::clamp(px, 0, 8);
        const int cy = std::clamp(py, 0, 8);
        drawRectInBuf(frame, kW, kH, 11 + cx * 12, 25 + cy * 12, 10, 10, 0xFF2563EBu);
    }
    (void)score;
}

std::string normalizeUrl(const std::string& raw) {
    if (raw.empty()) return "https://en.m.wikipedia.org";
    if (raw.rfind("http://", 0) == 0 || raw.rfind("https://", 0) == 0 || raw.rfind("file://", 0) == 0) {
        return raw;
    }
    if (raw.find('.') != std::string::npos && raw.find(' ') == std::string::npos) {
        return "https://" + raw;
    }
    return "https://duckduckgo.com/?q=" + raw;
}

uint16_t readLe16(const uint8_t* p) noexcept {
    return static_cast<uint16_t>(p[0]) | static_cast<uint16_t>(static_cast<uint16_t>(p[1]) << 8);
}

uint32_t readLe32(const uint8_t* p) noexcept {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

std::string trimAscii(const std::string& s) {
    size_t a = 0;
    while (a < s.size() && std::isspace(static_cast<unsigned char>(s[a]))) ++a;
    size_t b = s.size();
    while (b > a && std::isspace(static_cast<unsigned char>(s[b - 1]))) --b;
    return s.substr(a, b - a);
}

bool readZipEntries(const std::string& jarPath, std::unordered_map<std::string, std::vector<uint8_t>>& outEntries, std::string& outError) {
    std::ifstream in(jarPath, std::ios::binary | std::ios::ate);
    if (!in.is_open()) {
        outError = "Cannot open JAR file: " + jarPath;
        return false;
    }
    const std::streamsize sz = in.tellg();
    if (sz < 22 || sz > 32 * 1024 * 1024) {
        outError = "Invalid JAR size (limit 32 MB).";
        return false;
    }
    std::vector<uint8_t> data(static_cast<size_t>(sz));
    in.seekg(0, std::ios::beg);
    if (!in.read(reinterpret_cast<char*>(data.data()), sz)) {
        outError = "Failed reading JAR file.";
        return false;
    }
    const size_t minOff = (data.size() > 65557u) ? (data.size() - 65557u) : 0u;
    size_t eocd = std::string::npos;
    for (size_t i = data.size() - 22u; ; --i) {
        if (data[i] == 0x50u && data[i + 1] == 0x4Bu && data[i + 2] == 0x05u && data[i + 3] == 0x06u) {
            eocd = i;
            break;
        }
        if (i == minOff) break;
    }
    if (eocd == std::string::npos) {
        outError = "Corrupt JAR: ZIP directory not found.";
        return false;
    }
    const uint16_t count = readLe16(&data[eocd + 10]);
    const uint32_t cdOffset = readLe32(&data[eocd + 16]);
    size_t pos = cdOffset;
    for (uint16_t i = 0; i < count; ++i) {
        if (pos + 46u > data.size() || readLe32(&data[pos]) != 0x02014B50u) {
            break;
        }
        const uint16_t method = readLe16(&data[pos + 10]);
        const uint32_t compSize = readLe32(&data[pos + 20]);
        const uint16_t nameLen = readLe16(&data[pos + 28]);
        const uint16_t extraLen = readLe16(&data[pos + 30]);
        const uint16_t commentLen = readLe16(&data[pos + 32]);
        const uint32_t localOff = readLe32(&data[pos + 42]);
        if (pos + 46u + nameLen > data.size()) break;
        const std::string entryName(reinterpret_cast<const char*>(&data[pos + 46u]), nameLen);
        pos += 46u + nameLen + extraLen + commentLen;
        if (entryName.empty() || entryName.back() == '/') continue;
        if (localOff + 30u > data.size() || readLe32(&data[localOff]) != 0x04034B50u) continue;
        const uint16_t lNameLen = readLe16(&data[localOff + 26]);
        const uint16_t lExtraLen = readLe16(&data[localOff + 28]);
        const size_t payloadOff = static_cast<size_t>(localOff) + 30u + lNameLen + lExtraLen;
        if (payloadOff + compSize > data.size()) continue;
        if (method == 0u) {
            outEntries.emplace(entryName, std::vector<uint8_t>(data.begin() + static_cast<std::ptrdiff_t>(payloadOff),
                                                                data.begin() + static_cast<std::ptrdiff_t>(payloadOff + compSize)));
        } else if (method == 8u) {
            std::vector<uint8_t> inflated;
            if (NokiaImageCodec::inflateRawDeflate(&data[payloadOff], compSize, inflated)) {
                outEntries.emplace(entryName, std::move(inflated));
            }
        }
    }
    if (outEntries.empty()) {
        outError = "JAR archive has no readable entries.";
        return false;
    }
    return true;
}

std::string parseMidletMainClass(const std::unordered_map<std::string, std::vector<uint8_t>>& entries, const std::string& fallback) {
    auto it = entries.find("META-INF/MANIFEST.MF");
    if (it != entries.end()) {
        const std::string text(it->second.begin(), it->second.end());
        std::istringstream iss(text);
        std::string line;
        while (std::getline(iss, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.rfind("MIDlet-1:", 0) == 0) {
                const std::string val = trimAscii(line.substr(9));
                const size_t c1 = val.find(',');
                const size_t c2 = (c1 != std::string::npos) ? val.find(',', c1 + 1) : std::string::npos;
                if (c2 != std::string::npos) {
                    std::string cls = trimAscii(val.substr(c2 + 1));
                    for (char& ch : cls) if (ch == '.') ch = '/';
                    if (!cls.empty()) return cls;
                }
            }
        }
    }
    std::string fb = fallback;
    for (char& ch : fb) if (ch == '.') ch = '/';
    return fb;
}

int32_t nokiaKeyToMidpKey(NokiaKeyCode code) noexcept {
    switch (code) {
        case NOKIA_KEY_UP: return -1;
        case NOKIA_KEY_DOWN: return -2;
        case NOKIA_KEY_LEFT: return -3;
        case NOKIA_KEY_RIGHT: return -4;
        case NOKIA_KEY_SELECT: return -5;
        case NOKIA_KEY_SOFT_LEFT: return -6;
        case NOKIA_KEY_SOFT_RIGHT: return -7;
        case NOKIA_KEY_NUM_0: return '0';
        case NOKIA_KEY_NUM_1: return '1';
        case NOKIA_KEY_NUM_2: return '2';
        case NOKIA_KEY_NUM_3: return '3';
        case NOKIA_KEY_NUM_4: return '4';
        case NOKIA_KEY_NUM_5: return '5';
        case NOKIA_KEY_NUM_6: return '6';
        case NOKIA_KEY_NUM_7: return '7';
        case NOKIA_KEY_NUM_8: return '8';
        case NOKIA_KEY_NUM_9: return '9';
        case NOKIA_KEY_STAR: return '*';
        case NOKIA_KEY_HASH: return '#';
        default: return 0;
    }
}

void drawLineInBuf(std::vector<uint32_t>& buf, int32_t w, int32_t h, int32_t x0, int32_t y0, int32_t x1, int32_t y1, uint32_t argb) {
    const uint32_t rgba = NokiaFramebufferRenderer::argbToRgba(argb);
    int32_t dx = std::abs(x1 - x0);
    int32_t sx = x0 < x1 ? 1 : -1;
    int32_t dy = -std::abs(y1 - y0);
    int32_t sy = y0 < y1 ? 1 : -1;
    int32_t err = dx + dy;
    for (;;) {
        if (x0 >= 0 && x0 < w && y0 >= 0 && y0 < h) {
            buf[static_cast<size_t>(y0 * w + x0)] = rgba;
        }
        if (x0 == x1 && y0 == y1) break;
        const int32_t e2 = 2 * err;
        if (e2 >= dy) { err += dy; x0 += sx; }
        if (e2 <= dx) { err += dx; y0 += sy; }
    }
}

void drawTinyTextInBuf(std::vector<uint32_t>& buf, int32_t w, int32_t h, int32_t x, int32_t y, const std::string& text, uint32_t argb) {
    int32_t cx = x;
    for (char ch : text) {
        if (cx + 4 >= w) break;
        if (ch != ' ') {
            drawRectInBuf(buf, w, h, cx, y, 4, 6, argb);
        }
        cx += 5;
    }
}

class JarMidletSession final : public INokiaJvmHost {
public:
    static constexpr int32_t kW = 128;
    static constexpr int32_t kH = 160;

    JarMidletSession() : interpreter_(*this) {
        interpreter_.setMaxStepsPerCall(1000000ULL);
    }

    bool start(const std::string& jarPath, const std::string& fallbackClass, std::string& outError) {
        entries_.clear();
        classes_.clear();
        if (!readZipEntries(jarPath, entries_, outError)) {
            return false;
        }
        mainClass_ = parseMidletMainClass(entries_, fallbackClass);
        if (mainClass_.empty()) {
            outError = "MIDlet-1 main class not declared in MANIFEST.MF.";
            return false;
        }
        if (loadClass(mainClass_) == nullptr) {
            outError = "Main class missing or invalid: " + mainClass_;
            return false;
        }
        frame_.assign(static_cast<size_t>(kW * kH), NokiaFramebufferRenderer::argbToRgba(0xFF000000u));
        midletObj_ = interpreter_.newInstance(mainClass_);
        if (!midletObj_) {
            outError = "Failed instantiating MIDlet class.";
            return false;
        }
        auto initRes = interpreter_.invokeSpecial(JvmValue::ofObject(midletObj_), mainClass_, "<init>", "()V");
        if (!initRes.ok) {
            outError = initRes.errorMessage.empty() ? "MIDlet constructor failed." : initRes.errorMessage;
            return false;
        }
        auto startRes = interpreter_.invokeVirtual(JvmValue::ofObject(midletObj_), mainClass_, "startApp", "()V");
        if (!startRes.ok) {
            outError = startRes.errorMessage.empty() ? "MIDlet startApp() failed." : startRes.errorMessage;
            return false;
        }
        graphicsObj_ = interpreter_.makeObject("javax/microedition/lcdui/Graphics");
        active_ = true;
        repaint();
        return true;
    }

    void repaint() {
        if (!active_ || !currentDisplayable_ || !graphicsObj_) return;
        interpreter_.invokeVirtual(
            JvmValue::ofObject(currentDisplayable_),
            currentDisplayable_->className,
            "paint",
            "(Ljavax/microedition/lcdui/Graphics;)V",
            {JvmValue::ofObject(graphicsObj_)}
        );
        dirty_ = false;
    }

    void sendKey(NokiaKeyCode code) {
        if (!active_ || !currentDisplayable_) return;
        const int32_t mk = nokiaKeyToMidpKey(code);
        if (mk == 0) return;
        interpreter_.invokeVirtual(
            JvmValue::ofObject(currentDisplayable_),
            currentDisplayable_->className,
            "keyPressed",
            "(I)V",
            {JvmValue::ofInt(mk)}
        );
        if (dirty_) repaint();
    }

    void tick() {
        if (dirty_) repaint();
    }

    void destroy() {
        if (active_ && midletObj_) {
            interpreter_.invokeVirtual(JvmValue::ofObject(midletObj_), mainClass_, "destroyApp", "(Z)V", {JvmValue::ofInt(1)});
        }
        active_ = false;
    }

    [[nodiscard]] bool isActive() const noexcept { return active_; }
    [[nodiscard]] bool isDestroyed() const noexcept { return destroyed_; }
    [[nodiscard]] const std::vector<uint32_t>& frame() const noexcept { return frame_; }

    const JvmClassFile* loadClass(const std::string& internalName) override {
        auto cached = classes_.find(internalName);
        if (cached != classes_.end()) return cached->second.get();
        auto it = entries_.find(internalName + ".class");
        if (it == entries_.end()) return nullptr;
        auto cf = std::make_unique<JvmClassFile>();
        std::string err;
        if (!NokiaJvmCore::parseClassFile(it->second.data(), it->second.size(), *cf, err)) {
            return nullptr;
        }
        const JvmClassFile* ptr = cf.get();
        classes_.emplace(internalName, std::move(cf));
        return ptr;
    }

    bool isSubclassOf(const std::string& subName, const std::string& superName) override {
        std::string cur = subName;
        for (int depth = 0; depth < 32 && !cur.empty(); ++depth) {
            if (cur == superName) return true;
            if (const JvmClassFile* cf = loadClass(cur)) {
                cur = cf->superName;
            } else {
                cur = NokiaJvmCore::hostSuperClass(cur);
            }
        }
        return false;
    }

    JvmHostCallResult invokeHostMethod(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const JvmValue& receiver,
        const std::vector<JvmValue>& args,
        bool,
        bool
    ) override {
        JvmHostCallResult res;
        if (name == "<init>" && (owner == "java/lang/Object" || owner == "javax/microedition/midlet/MIDlet" ||
            owner == "javax/microedition/lcdui/Displayable" || owner == "javax/microedition/lcdui/Canvas" ||
            owner == "javax/microedition/lcdui/game/GameCanvas")) {
            res.handled = true;
            return res;
        }
        if (owner == "java/lang/System" && name == "currentTimeMillis") {
            res.handled = true;
            res.returnValue = JvmValue::ofLong(0);
            return res;
        }
        if (owner == "java/lang/Thread" && (name == "yield" || name == "sleep")) {
            res.handled = true;
            return res;
        }
        if ((owner == "java/lang/StringBuilder" || owner == "java/lang/StringBuffer")) {
            res.handled = true;
            if (name == "<init>" && receiver.objVal) {
                receiver.objVal->fields["__buf"] = JvmValue::ofString(args.empty() ? "" : args[0].strVal);
                return res;
            }
            if (name == "append" && receiver.objVal) {
                std::string cur = receiver.objVal->fields["__buf"].strVal;
                if (!args.empty()) {
                    if (args[0].kind == JvmValueKind::STRING) cur += args[0].strVal;
                    else if (args[0].kind == JvmValueKind::INT) cur += std::to_string(args[0].intVal);
                    else if (args[0].kind == JvmValueKind::LONG) cur += std::to_string(args[0].longVal);
                }
                receiver.objVal->fields["__buf"] = JvmValue::ofString(cur);
                res.returnValue = receiver;
                return res;
            }
            if (name == "toString" && receiver.objVal) {
                res.returnValue = JvmValue::ofString(receiver.objVal->fields["__buf"].strVal);
                return res;
            }
        }
        if (owner == "javax/microedition/midlet/MIDlet") {
            if (name == "notifyDestroyed") {
                destroyed_ = true;
                active_ = false;
                res.handled = true;
                res.destroyed = true;
                return res;
            }
            if (name == "getAppProperty") {
                res.handled = true;
                res.returnValue = JvmValue::nullRef();
                return res;
            }
        }
        if (owner == "javax/microedition/lcdui/Display") {
            res.handled = true;
            if (name == "getDisplay") {
                if (!displayObj_) displayObj_ = interpreter_.makeObject("javax/microedition/lcdui/Display");
                res.returnValue = JvmValue::ofObject(displayObj_);
                return res;
            }
            if (name == "setCurrent" && !args.empty()) {
                currentDisplayable_ = args[0].objVal;
                dirty_ = true;
                return res;
            }
            if (name == "getCurrent") {
                res.returnValue = JvmValue::ofObject(currentDisplayable_);
                return res;
            }
        }
        if (owner == "javax/microedition/lcdui/Canvas" || owner == "javax/microedition/lcdui/Displayable" ||
            owner == "javax/microedition/lcdui/game/GameCanvas") {
            res.handled = true;
            if (name == "getWidth") { res.returnValue = JvmValue::ofInt(kW); return res; }
            if (name == "getHeight") { res.returnValue = JvmValue::ofInt(kH); return res; }
            if (name == "repaint" || name == "serviceRepaints" || name == "flushGraphics") {
                dirty_ = true;
                return res;
            }
            if (name == "setFullScreenMode") return res;
            if (name == "getGraphics") {
                if (!graphicsObj_) graphicsObj_ = interpreter_.makeObject("javax/microedition/lcdui/Graphics");
                res.returnValue = JvmValue::ofObject(graphicsObj_);
                return res;
            }
            if (name == "getGameAction" && !args.empty()) {
                res.returnValue = JvmValue::ofInt(NokiaJvmCore::midpKeyToGameAction(args[0].intVal));
                return res;
            }
        }
        if (owner == "javax/microedition/lcdui/Graphics") {
            res.handled = true;
            if (name == "setColor") {
                if (args.size() == 1) drawColor_ = 0xFF000000u | static_cast<uint32_t>(args[0].asInt() & 0xFFFFFF);
                else if (args.size() == 3) {
                    const uint32_t r = static_cast<uint32_t>(std::clamp(args[0].asInt(), 0, 255));
                    const uint32_t g = static_cast<uint32_t>(std::clamp(args[1].asInt(), 0, 255));
                    const uint32_t b = static_cast<uint32_t>(std::clamp(args[2].asInt(), 0, 255));
                    drawColor_ = 0xFF000000u | (r << 16) | (g << 8) | b;
                }
                return res;
            }
            if (name == "getColor") { res.returnValue = JvmValue::ofInt(static_cast<int32_t>(drawColor_ & 0xFFFFFFu)); return res; }
            if (name == "fillRect" && args.size() >= 4) {
                drawRectInBuf(frame_, kW, kH, args[0].asInt(), args[1].asInt(), args[2].asInt(), args[3].asInt(), drawColor_);
                return res;
            }
            if (name == "drawRect" && args.size() >= 4) {
                const int32_t x = args[0].asInt(), y = args[1].asInt(), rw = args[2].asInt(), rh = args[3].asInt();
                drawRectInBuf(frame_, kW, kH, x, y, rw, 1, drawColor_);
                drawRectInBuf(frame_, kW, kH, x, y + rh, rw, 1, drawColor_);
                drawRectInBuf(frame_, kW, kH, x, y, 1, rh, drawColor_);
                drawRectInBuf(frame_, kW, kH, x + rw, y, 1, rh, drawColor_);
                return res;
            }
            if (name == "drawLine" && args.size() >= 4) {
                drawLineInBuf(frame_, kW, kH, args[0].asInt(), args[1].asInt(), args[2].asInt(), args[3].asInt(), drawColor_);
                return res;
            }
            if (name == "fillArc" && args.size() >= 4) {
                drawRectInBuf(frame_, kW, kH, args[0].asInt(), args[1].asInt(), args[2].asInt(), args[3].asInt(), drawColor_);
                return res;
            }
            if (name == "drawString" && args.size() >= 3) {
                drawTinyTextInBuf(frame_, kW, kH, args[1].asInt(), args[2].asInt(), args[0].strVal, drawColor_);
                return res;
            }
            if (name == "getClipX" || name == "getClipY") { res.returnValue = JvmValue::ofInt(0); return res; }
            if (name == "getClipWidth") { res.returnValue = JvmValue::ofInt(kW); return res; }
            if (name == "getClipHeight") { res.returnValue = JvmValue::ofInt(kH); return res; }
            if (name == "setClip") return res;
        }
        (void)descriptor;
        return res;
    }

    JvmHostCallResult readHostStaticField(const std::string&, const std::string&, const std::string&) override {
        return JvmHostCallResult{};
    }

    void onUnsupportedCall(const std::string&, const std::string&, const std::string&) override {}

private:
    std::unordered_map<std::string, std::vector<uint8_t>> entries_;
    std::unordered_map<std::string, std::unique_ptr<JvmClassFile>> classes_;
    NokiaJvmInterpreter interpreter_;
    std::string mainClass_;
    std::shared_ptr<JvmObjectInstance> midletObj_;
    std::shared_ptr<JvmObjectInstance> displayObj_;
    std::shared_ptr<JvmObjectInstance> currentDisplayable_;
    std::shared_ptr<JvmObjectInstance> graphicsObj_;
    std::vector<uint32_t> frame_;
    uint32_t drawColor_ = 0xFFFFFFFFu;
    bool active_ = false;
    bool destroyed_ = false;
    bool dirty_ = true;
};

std::unique_ptr<JarMidletSession>& activeJvmSession() {
    static std::unique_ptr<JarMidletSession> s_session;
    return s_session;
}

} // namespace

void NokiaOsRuntime::stepJ2meSimulation(NokiaKeyCode keyPressed) {
    if (oaw_.j2mePaused) return;
    if (keyPressed == NOKIA_KEY_UP || keyPressed == NOKIA_KEY_NUM_2) {
        oaw_.j2meDir = 0;
        oaw_.j2mePlayerY = (oaw_.j2mePlayerY + 17) % 18;
    } else if (keyPressed == NOKIA_KEY_RIGHT || keyPressed == NOKIA_KEY_NUM_6) {
        oaw_.j2meDir = 1;
        oaw_.j2mePlayerX = (oaw_.j2mePlayerX + 1) % 16;
    } else if (keyPressed == NOKIA_KEY_DOWN || keyPressed == NOKIA_KEY_NUM_8) {
        oaw_.j2meDir = 2;
        oaw_.j2mePlayerY = (oaw_.j2mePlayerY + 1) % 18;
    } else if (keyPressed == NOKIA_KEY_LEFT || keyPressed == NOKIA_KEY_NUM_4) {
        oaw_.j2meDir = 3;
        oaw_.j2mePlayerX = (oaw_.j2mePlayerX + 15) % 16;
    } else if (keyPressed == NOKIA_KEY_NONE) {
        if (oaw_.j2meGameKind == 0) {
            if (oaw_.j2meDir == 0) oaw_.j2mePlayerY = (oaw_.j2mePlayerY + 17) % 18;
            else if (oaw_.j2meDir == 1) oaw_.j2mePlayerX = (oaw_.j2mePlayerX + 1) % 16;
            else if (oaw_.j2meDir == 2) oaw_.j2mePlayerY = (oaw_.j2mePlayerY + 1) % 18;
            else oaw_.j2mePlayerX = (oaw_.j2mePlayerX + 15) % 16;
        } else if (oaw_.j2meGameKind == 1) {
            oaw_.j2mePlayerX += oaw_.j2meVx;
            oaw_.j2mePlayerY += oaw_.j2meVy;
            if (oaw_.j2mePlayerX <= 0 || oaw_.j2mePlayerX >= 14) oaw_.j2meVx = -oaw_.j2meVx;
            if (oaw_.j2mePlayerY <= 0 || oaw_.j2mePlayerY >= 15) oaw_.j2meVy = -oaw_.j2meVy;
        } else if (oaw_.j2meGameKind == 2) {
            oaw_.j2meTargetX = (oaw_.j2meTargetX > 1) ? (oaw_.j2meTargetX - 1) : 15;
        }
    }

    if (oaw_.j2mePlayerX == oaw_.j2meTargetX && oaw_.j2mePlayerY == oaw_.j2meTargetY) {
        oaw_.j2meScore += 10;
        oaw_.j2meTargetX = (oaw_.j2meTargetX * 5 + 3) % 15 + 1;
        oaw_.j2meTargetY = (oaw_.j2meTargetY * 7 + 5) % 15 + 1;
        core_.playBeep(1320u, 55u);
    }

    ++oaw_.j2meTickCount;
    renderJ2meFrameBuffer(
        oaw_.j2meFrame, oaw_.j2meGameKind,
        oaw_.j2mePlayerX, oaw_.j2mePlayerY,
        oaw_.j2meTargetX, oaw_.j2meTargetY,
        oaw_.j2meTickCount, oaw_.j2meScore
    );
}

void NokiaOsRuntime::tickOrgAppsWeb(uint64_t nowMs) {
    if (oaw_.timerRunning && oaw_.timerLastTickMs > 0 && nowMs > oaw_.timerLastTickMs) {
        const uint64_t dt = nowMs - oaw_.timerLastTickMs;
        oaw_.timerLastTickMs = nowMs;
        if (static_cast<int64_t>(dt) >= oaw_.timerRemainMs) {
            oaw_.timerRemainMs = 0;
            oaw_.timerRunning = false;
            oaw_.timerDone = true;
            core_.playBeep(1480u, 240u);
            core_.vibrate(300u);
            showToast("Timer finished!", nowMs);
        } else {
            oaw_.timerRemainMs -= static_cast<int64_t>(dt);
        }
    }

    if (oaw_.swRunning && oaw_.swLastTickMs > 0 && nowMs > oaw_.swLastTickMs) {
        oaw_.swElapsedMs += (nowMs - oaw_.swLastTickMs);
        oaw_.swLastTickMs = nowMs;
    }

    if (core_.uiEngine_.currentScreenId() == NokiaUiScreenId::J2ME_RUNNER && !oaw_.j2mePaused &&
        (oaw_.j2meLastStepMs == 0 || nowMs >= oaw_.j2meLastStepMs + 220ULL)) {
        oaw_.j2meLastStepMs = nowMs;
        if (oaw_.j2meUsingJvm && activeJvmSession() && activeJvmSession()->isActive()) {
            activeJvmSession()->tick();
            oaw_.j2meFrame = activeJvmSession()->frame();
            ++oaw_.j2meTickCount;
        } else if (!oaw_.j2meUsingJvm) {
            stepJ2meSimulation(NOKIA_KEY_NONE);
        }
    }
}

bool NokiaOsRuntime::handleOrgAppsWebRoute(const std::string& route) {
    if (route == "alarm_clock") {
        oaw_.alarmViewMode = 0;
        oaw_.alarmEditDigitBuf.clear();
        const auto alarms = core_.db_.listAlarms();
        const int32_t cnt = static_cast<int32_t>(alarms.size()) + 1;
        oaw_.alarmListSel = std::clamp(oaw_.alarmListSel, 0, cnt - 1);
        core_.uiEngine_.pushScreen("alarm_clock", "Alarms", "Options", alarms.empty() ? "Add" : "Edit", "Back", cnt, oaw_.alarmListSel);
        return true;
    }
    if (route == "world_clock") {
        oaw_.worldClockIndex = std::clamp(oaw_.worldClockIndex, 0, kWorldCityCount - 1);
        core_.uiEngine_.pushScreen("world_clock", "World clock", "Options", "Next", "Back", kWorldCityCount, oaw_.worldClockIndex);
        return true;
    }
    if (route == "calendar_month") {
        core_.uiEngine_.pushScreen("calendar_month", monthYearTitle(oaw_.calYear, oaw_.calMonth), "Options", "Add", "Back", 0, 0);
        return true;
    }
    if (route == "to_do_list") {
        int32_t cnt = 0;
        for (const auto& ev : core_.db_.listCalendarEvents()) if (ev.type == "Todo") ++cnt;
        core_.uiEngine_.pushScreen("to_do_list", "To-do list", "Options", "Toggle", "Back", cnt, 0);
        return true;
    }
    if (route == "notes_list") {
        const auto notes = core_.db_.listNotes();
        core_.uiEngine_.pushScreen("notes_list", "Notes", "Options", notes.empty() ? "New" : "Open", "Back", static_cast<int32_t>(notes.size()), 0);
        return true;
    }
    if (route == "note_edit") {
        core_.uiEngine_.pushScreen("note_edit", oaw_.editingNoteId == 0 ? "New note" : "Edit note", "Options", "Edit", "Back", 0, 0);
        return true;
    }
    if (route == "calculator") {
        core_.uiEngine_.pushScreen("calculator", "Calculator", "Clear", "=", "Back", 0, 0);
        return true;
    }
    if (route == "countdown_timer") {
        const bool canReset = !oaw_.timerRunning && (oaw_.timerRemainMs < static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL);
        core_.uiEngine_.pushScreen("countdown_timer", "Timer", "Set", oaw_.timerRunning ? "Pause" : "Start", canReset ? "Reset" : "Back", 0, 0);
        return true;
    }
    if (route == "stopwatch") {
        core_.uiEngine_.pushScreen("stopwatch", "Stopwatch", "Lap", oaw_.swRunning ? "Stop" : "Start", (!oaw_.swRunning && oaw_.swElapsedMs > 0) ? "Reset" : "Back", static_cast<int32_t>(oaw_.swLaps.size()), 0);
        return true;
    }
    if (route == "applications_home") {
        core_.uiEngine_.pushScreen("applications_home", "Apps & Games", "Options", "Open", "Back", 5, 0);
        return true;
    }
    if (route == "app_category") {
        int32_t cnt = 0;
        for (const auto& a : core_.db_.listJ2meApps()) if (a.category == oaw_.appCategory) ++cnt;
        core_.uiEngine_.pushScreen("app_category", oaw_.appCategory, "Options", "Launch", "Back", cnt, 0);
        return true;
    }
    if (route == "j2me_installer") {
        pendingPickTarget_ = PendingPickTarget::J2ME_JAR_IMPORT;
        if (core_.hal_.host.request_action != nullptr) {
            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PICK_FILE, "application/java-archive", "jar");
        }
        core_.uiEngine_.pushScreen("j2me_installer", "JAR Installer", "Pick JAR", "Install", "Back", 2, 0);
        return true;
    }
    if (route == "j2me_compat_report") {
        oaw_.compatReportText = "CLDC 1.1 / MIDP 2.0 Verified\nHeap: 2048 KB\nGPOS Engine: Active\nCanvas: Adaptive Scale";
        core_.uiEngine_.pushScreen("j2me_compat_report", "Compatibility", "Launch", "", "Back", 0, 0);
        return true;
    }
    if (route == "j2me_runner") {
        oaw_.j2mePaused = false;
        oaw_.j2meScore = 0;
        oaw_.j2meTickCount = 0;
        oaw_.j2meLastStepMs = lastTickMs_;
        oaw_.j2meError.clear();
        if (oaw_.j2meUsingJvm) {
            if (!activeJvmSession() || !activeJvmSession()->isActive()) {
                openConfirmDialog("MIDlet Error", oaw_.j2meError.empty() ? "No active JAR session." : oaw_.j2meError, nullptr);
                return true;
            }
            oaw_.j2meFrame = activeJvmSession()->frame();
        } else {
            renderJ2meFrameBuffer(
                oaw_.j2meFrame, oaw_.j2meGameKind,
                oaw_.j2mePlayerX, oaw_.j2mePlayerY,
                oaw_.j2meTargetX, oaw_.j2meTargetY,
                oaw_.j2meTickCount, oaw_.j2meScore
            );
        }
        core_.uiEngine_.pushScreen("j2me_runner", oaw_.activeAppName, "Pause", "Action", "Exit", 0, 0);
        return true;
    }
    if (route == "browser_address_bar") {
        openTextInput(TextInputConfig{"Go to address", oaw_.browserUrl, "https://...", NokiaInputService::kTypeUrl, 256, false, false, ""}, [this](const std::string& raw) {
            if (raw.empty()) return;
            oaw_.browserUrl = normalizeUrl(raw);
            navigateToRoute("web_browser_view");
        });
        return true;
    }
    if (route == "web_browser_view") {
        oaw_.browserProgressPct = 20;
        core_.uiEngine_.pushScreen("web_browser_view", "Browser", "Options", "Scroll", "Back", 0, 0);
        return true;
    }
    if (route == "bookmarks_list" || route == "browser_history") {
        const std::string folder = (route == "browser_history") ? "History" : "Bookmarks";
        int32_t cnt = 0;
        for (const auto& b : core_.db_.listBookmarks()) if (b.folder == folder) ++cnt;
        core_.uiEngine_.pushScreen(route, folder, "Options", "Go to", "Back", cnt, 0);
        return true;
    }
    if (route == "browser_downloads") {
        const auto dls = core_.db_.listBrowserDownloads();
        core_.uiEngine_.pushScreen("browser_downloads", "Downloads", "Options", "Open", "Back", static_cast<int32_t>(dls.size()), 0);
        return true;
    }
    if (route == "browser_tabs") {
        if (oaw_.browserTabs.empty()) oaw_.browserTabs.emplace_back("Home", oaw_.browserUrl);
        core_.uiEngine_.pushScreen("browser_tabs", "Tabs", "Options", "Switch", "Back", static_cast<int32_t>(oaw_.browserTabs.size()), oaw_.browserActiveTab);
        return true;
    }
    if (route == "browser_page_info") {
        core_.uiEngine_.pushScreen("browser_page_info", "Page info", "", "", "Back", 0, 0);
        return true;
    }
    if (route == "browser_settings") {
        core_.uiEngine_.pushScreen("browser_settings", "Browser set.", "Select", "Toggle", "Back", 4, 0);
        return true;
    }
    if (route == "clear_browsing_data") {
        openConfirmDialog("Clear browsing data?", "Clear history, cache and cookies?", [this]() {
            core_.db_.clearBookmarksFolder("History");
            showToast("Browsing history cleared");
        });
        return true;
    }
    return false;
}

bool NokiaOsRuntime::handleOrgAppsWebKey(NokiaUiScreenId sid, NokiaKeyCode code, bool isLongPress, uint64_t nowMs) {
    auto moveSel = [&](int32_t count) {
        core_.uiEngine_.setItemCount(count);
        if (code == NOKIA_KEY_UP) (void)core_.uiEngine_.moveSelection(-1, count, true);
        if (code == NOKIA_KEY_DOWN) (void)core_.uiEngine_.moveSelection(1, count, true);
    };

    if (sid == NokiaUiScreenId::WORLD_CLOCK) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_LEFT || code == NOKIA_KEY_UP) {
            oaw_.worldClockIndex = (oaw_.worldClockIndex - 1 + kWorldCityCount) % kWorldCityCount;
            core_.uiEngine_.setSelectedIndex(oaw_.worldClockIndex);
            return true;
        }
        if (code == NOKIA_KEY_RIGHT || code == NOKIA_KEY_DOWN || code == NOKIA_KEY_SELECT) {
            oaw_.worldClockIndex = (oaw_.worldClockIndex + 1) % kWorldCityCount;
            core_.uiEngine_.setSelectedIndex(oaw_.worldClockIndex);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::ALARM_CLOCK) {
        auto loadAlarmIntoEditor = [&](const DbAlarm& a) {
            oaw_.alarmEditId = a.id;
            parseAlarmTimeHm24(a.timeHm, oaw_.alarmEditHour24, oaw_.alarmEditMin);
            oaw_.alarmEditRepeatMask = a.repeatDaily ? 0x7F : a.repeatDaysMask;
            oaw_.alarmEditSound = a.ringtone.empty() ? "Beep" : a.ringtone;
            oaw_.alarmEditEnabled = a.isEnabled;
            oaw_.alarmEditVibrate = a.vibrate;
            oaw_.alarmEditLabel = a.label.empty() ? "Alarm" : a.label;
            int32_t vol = 3;
            int32_t snz = 5;
            if (core_.db_.isOpen()) {
                try { vol = std::clamp(std::stoi(core_.db_.getSetting("alarm_vol_" + std::to_string(a.id), "3")), 1, 5); } catch (...) {}
                try { snz = std::stoi(core_.db_.getSetting("alarm_snooze_" + std::to_string(a.id), "5")); } catch (...) {}
            }
            if (snz != 0 && snz != 5 && snz != 10 && snz != 15) snz = 5;
            oaw_.alarmEditVol = vol;
            oaw_.alarmEditSnoozeMin = snz;
            oaw_.alarmEditSeg = 0;
            oaw_.alarmEditDigitBuf.clear();
            oaw_.alarmSettingsSel = 0;
        };

        auto startNewAlarm = [&]() {
            oaw_.alarmEditId = 0;
            oaw_.alarmEditHour24 = 6;
            oaw_.alarmEditMin = 30;
            oaw_.alarmEditRepeatMask = 0x3E;
            oaw_.alarmEditSound = "Beep";
            oaw_.alarmEditVol = 3;
            oaw_.alarmEditSnoozeMin = 5;
            oaw_.alarmEditEnabled = true;
            oaw_.alarmEditVibrate = true;
            oaw_.alarmEditLabel = "Alarm";
            oaw_.alarmEditSeg = 0;
            oaw_.alarmEditDigitBuf.clear();
            oaw_.alarmSettingsSel = 0;
            oaw_.alarmTimeFromSettings = false;
            oaw_.alarmViewMode = 1; // Set time
        };

        if (oaw_.alarmViewMode == 0) {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            const auto alarms = core_.db_.listAlarms();
            const int32_t count = static_cast<int32_t>(alarms.size()) + 1;
            oaw_.alarmListSel = std::clamp(oaw_.alarmListSel, 0, count - 1);
            if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
                moveSel(count);
                oaw_.alarmListSel = core_.uiEngine_.currentSelectedIndex();
                return true;
            }
            if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
            if (code == NOKIA_KEY_SELECT) {
                const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
                oaw_.alarmListSel = idx;
                if (idx == static_cast<int32_t>(alarms.size())) {
                    startNewAlarm();
                } else {
                    loadAlarmIntoEditor(alarms[static_cast<size_t>(idx)]);
                    oaw_.alarmViewMode = 2; // Alarm settings
                }
                return true;
            }
            return true;
        }

        if (oaw_.alarmViewMode == 1) {
            // Set time screen: Back | Next | Clear
            if (code == NOKIA_KEY_SOFT_LEFT) {
                oaw_.alarmEditDigitBuf.clear();
                if (oaw_.alarmTimeFromSettings) {
                    oaw_.alarmEditHour24 = oaw_.alarmOrigHour24;
                    oaw_.alarmEditMin = oaw_.alarmOrigMin;
                    oaw_.alarmTimeFromSettings = false;
                    oaw_.alarmViewMode = 2;
                } else {
                    oaw_.alarmViewMode = 0;
                }
                return true;
            }
            if (code == NOKIA_KEY_SOFT_RIGHT) {
                // Clear
                if (!oaw_.alarmEditDigitBuf.empty()) {
                    oaw_.alarmEditDigitBuf.pop_back();
                } else if (oaw_.alarmEditSeg == 0) {
                    oaw_.alarmEditHour24 = (oaw_.alarmEditHour24 >= 12) ? 12 : 0;
                } else if (oaw_.alarmEditSeg == 1) {
                    oaw_.alarmEditMin = 0;
                } else {
                    oaw_.alarmEditHour24 %= 12;
                }
                return true;
            }
            if (code == NOKIA_KEY_LEFT) {
                oaw_.alarmEditDigitBuf.clear();
                oaw_.alarmEditSeg = (oaw_.alarmEditSeg + 2) % 3;
                return true;
            }
            if (code == NOKIA_KEY_RIGHT) {
                oaw_.alarmEditDigitBuf.clear();
                oaw_.alarmEditSeg = (oaw_.alarmEditSeg + 1) % 3;
                return true;
            }
            if (code == NOKIA_KEY_SELECT) {
                oaw_.alarmEditDigitBuf.clear();
                if (oaw_.alarmEditSeg < 2) {
                    ++oaw_.alarmEditSeg;
                } else {
                    oaw_.alarmTimeFromSettings = false;
                    oaw_.alarmViewMode = 2; // Go to Alarm settings
                }
                return true;
            }
            if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
                oaw_.alarmEditDigitBuf.clear();
                const int32_t dir = (code == NOKIA_KEY_UP) ? 1 : -1;
                if (oaw_.alarmEditSeg == 0) {
                    const bool pm = (oaw_.alarmEditHour24 >= 12);
                    int32_t h12 = oaw_.alarmEditHour24 % 12;
                    h12 = (h12 + dir + 12) % 12;
                    oaw_.alarmEditHour24 = (pm ? 12 : 0) + h12;
                } else if (oaw_.alarmEditSeg == 1) {
                    oaw_.alarmEditMin = (oaw_.alarmEditMin + dir + 60) % 60;
                } else {
                    oaw_.alarmEditHour24 = (oaw_.alarmEditHour24 + 12) % 24;
                }
                return true;
            }
            if (!isLongPress && code >= NOKIA_KEY_NUM_0 && code <= NOKIA_KEY_NUM_9) {
                const int32_t d = static_cast<int32_t>(code - NOKIA_KEY_NUM_0);
                if (oaw_.alarmEditSeg == 2) {
                    oaw_.alarmEditHour24 = (d % 2 == 0) ? (oaw_.alarmEditHour24 % 12) : (12 + (oaw_.alarmEditHour24 % 12));
                    return true;
                }
                oaw_.alarmEditDigitBuf.push_back(static_cast<char>('0' + d));
                if (oaw_.alarmEditSeg == 0) {
                    const bool pm = (oaw_.alarmEditHour24 >= 12);
                    if (oaw_.alarmEditDigitBuf.size() == 1u) {
                        const int32_t h12 = (d == 0) ? 0 : d;
                        oaw_.alarmEditHour24 = (pm ? 12 : 0) + (h12 % 12);
                    } else {
                        const int32_t val = std::atoi(oaw_.alarmEditDigitBuf.c_str());
                        if (val >= 1 && val <= 12) {
                            oaw_.alarmEditHour24 = (pm ? 12 : 0) + (val % 12);
                        } else if (val >= 13 && val <= 23) {
                            oaw_.alarmEditHour24 = val;
                        } else if (val == 0) {
                            oaw_.alarmEditHour24 = pm ? 12 : 0;
                        } else {
                            oaw_.alarmEditHour24 = (pm ? 12 : 0) + (d % 12);
                        }
                        oaw_.alarmEditDigitBuf.clear();
                        oaw_.alarmEditSeg = 1;
                    }
                } else {
                    if (oaw_.alarmEditDigitBuf.size() == 1u) {
                        if (d <= 5) {
                            oaw_.alarmEditMin = d * 10;
                        } else {
                            oaw_.alarmEditMin = d;
                            oaw_.alarmEditDigitBuf.clear();
                            oaw_.alarmEditSeg = 2;
                        }
                    } else {
                        int32_t val = std::clamp(std::atoi(oaw_.alarmEditDigitBuf.c_str()), 0, 59);
                        oaw_.alarmEditMin = val;
                        oaw_.alarmEditDigitBuf.clear();
                        oaw_.alarmEditSeg = 2;
                    }
                }
                return true;
            }
            return true;
        }

        if (oaw_.alarmViewMode == 3) {
            // Repeat sub-screen: Save (LEFT) | Select/Toggle (CENTER) | Back (RIGHT)
            if (code == NOKIA_KEY_SOFT_LEFT) {
                oaw_.alarmEditRepeatMask = (oaw_.alarmRepeatDraftMask & 0x7F);
                oaw_.alarmViewMode = 2;
                return true;
            }
            if (code == NOKIA_KEY_SOFT_RIGHT) {
                oaw_.alarmViewMode = 2;
                return true;
            }
            if (code == NOKIA_KEY_UP) {
                oaw_.alarmRepeatRowSel = (oaw_.alarmRepeatRowSel + 2) % 3;
                return true;
            }
            if (code == NOKIA_KEY_DOWN) {
                oaw_.alarmRepeatRowSel = (oaw_.alarmRepeatRowSel + 1) % 3;
                return true;
            }
            if (code == NOKIA_KEY_LEFT) {
                if (oaw_.alarmRepeatRowSel == 2) {
                    oaw_.alarmRepeatDayIdx = (oaw_.alarmRepeatDayIdx + 6) % 7;
                }
                return true;
            }
            if (code == NOKIA_KEY_RIGHT) {
                if (oaw_.alarmRepeatRowSel == 2) {
                    oaw_.alarmRepeatDayIdx = (oaw_.alarmRepeatDayIdx + 1) % 7;
                }
                return true;
            }
            if (!isLongPress && code >= NOKIA_KEY_NUM_1 && code <= NOKIA_KEY_NUM_7) {
                const int32_t d = static_cast<int32_t>(code - NOKIA_KEY_NUM_1);
                oaw_.alarmRepeatRowSel = 2;
                oaw_.alarmRepeatDayIdx = d;
                oaw_.alarmRepeatDraftMask ^= (1 << d);
                return true;
            }
            if (code == NOKIA_KEY_SELECT) {
                if (oaw_.alarmRepeatRowSel == 0) {
                    oaw_.alarmRepeatDraftMask = 0; // Once
                } else if (oaw_.alarmRepeatRowSel == 1) {
                    oaw_.alarmRepeatDraftMask = 0x7F; // Daily
                } else {
                    oaw_.alarmRepeatDraftMask ^= (1 << std::clamp(oaw_.alarmRepeatDayIdx, 0, 6));
                }
                return true;
            }
            return true;
        }

        // Alarm settings screen: Save (LEFT) | Open/Change (CENTER) | Cancel (RIGHT)
        if (code == NOKIA_KEY_SOFT_LEFT) {
            DbAlarm a;
            a.id = oaw_.alarmEditId;
            a.label = oaw_.alarmEditLabel.empty() ? "Alarm" : oaw_.alarmEditLabel;
            a.timeHm = formatAlarmTimeHm24(oaw_.alarmEditHour24, oaw_.alarmEditMin);
            a.isEnabled = true;
            a.repeatDaily = (oaw_.alarmEditRepeatMask == 0x7F);
            a.repeatDaysMask = oaw_.alarmEditRepeatMask;
            a.ringtone = oaw_.alarmEditSound.empty() ? "Beep" : oaw_.alarmEditSound;
            a.vibrate = oaw_.alarmEditVibrate;
            const int64_t savedId = core_.db_.saveAlarm(a);
            if (savedId > 0 && core_.db_.isOpen()) {
                core_.db_.setSetting("alarm_vol_" + std::to_string(savedId), std::to_string(std::clamp(oaw_.alarmEditVol, 1, 5)));
                core_.db_.setSetting("alarm_snooze_" + std::to_string(savedId), std::to_string(oaw_.alarmEditSnoozeMin));
            }
            oaw_.alarmViewMode = 0;
            const int32_t newCnt = static_cast<int32_t>(core_.db_.listAlarms().size()) + 1;
            oaw_.alarmListSel = std::clamp(oaw_.alarmListSel, 0, newCnt - 1);
            core_.uiEngine_.setItemCount(newCnt);
            core_.uiEngine_.setSelectedIndex(oaw_.alarmListSel);
            showToast("Alarm saved " + formatAlarmTime12h(oaw_.alarmEditHour24, oaw_.alarmEditMin), nowMs);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            oaw_.alarmViewMode = 0;
            return true;
        }
        if (code == NOKIA_KEY_UP) {
            oaw_.alarmSettingsSel = (oaw_.alarmSettingsSel + 5) % 6;
            return true;
        }
        if (code == NOKIA_KEY_DOWN) {
            oaw_.alarmSettingsSel = (oaw_.alarmSettingsSel + 1) % 6;
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_LEFT || code == NOKIA_KEY_RIGHT) {
            const int32_t dir = (code == NOKIA_KEY_LEFT) ? -1 : 1;
            switch (oaw_.alarmSettingsSel) {
                case 0:
                    if (code == NOKIA_KEY_SELECT) {
                        oaw_.alarmOrigHour24 = oaw_.alarmEditHour24;
                        oaw_.alarmOrigMin = oaw_.alarmEditMin;
                        oaw_.alarmTimeFromSettings = true;
                        oaw_.alarmEditSeg = 0;
                        oaw_.alarmEditDigitBuf.clear();
                        oaw_.alarmViewMode = 1;
                    }
                    break;
                case 1:
                    if (code == NOKIA_KEY_SELECT) {
                        oaw_.alarmRepeatDraftMask = (oaw_.alarmEditRepeatMask & 0x7F);
                        oaw_.alarmRepeatRowSel = (oaw_.alarmRepeatDraftMask == 0) ? 0 : (oaw_.alarmRepeatDraftMask == 0x7F ? 1 : 2);
                        oaw_.alarmRepeatDayIdx = 1;
                        oaw_.alarmViewMode = 3;
                    } else {
                        oaw_.alarmEditRepeatMask = nextAlarmRepeatMask(oaw_.alarmEditRepeatMask);
                    }
                    break;
                case 2:
                    oaw_.alarmEditSound = nextAlarmSound(oaw_.alarmEditSound);
                    break;
                case 3:
                    if (code == NOKIA_KEY_SELECT) {
                        oaw_.alarmEditVol = (oaw_.alarmEditVol % 5) + 1;
                    } else {
                        oaw_.alarmEditVol = std::clamp(oaw_.alarmEditVol + dir, 1, 5);
                    }
                    break;
                case 4:
                    oaw_.alarmEditSnoozeMin = nextAlarmSnoozeMin(oaw_.alarmEditSnoozeMin);
                    break;
                case 5:
                    oaw_.alarmEditVibrate = !oaw_.alarmEditVibrate;
                    if (oaw_.alarmEditVibrate) core_.vibrate(60u);
                    break;
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CALENDAR_MONTH) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        const int32_t dim = daysInMonthOrg(oaw_.calYear, oaw_.calMonth);
        if (code == NOKIA_KEY_LEFT) {
            if (oaw_.calSelectedDay > 1) {
                --oaw_.calSelectedDay;
            } else {
                if (oaw_.calMonth == 0) { --oaw_.calYear; oaw_.calMonth = 11; }
                else --oaw_.calMonth;
                oaw_.calSelectedDay = daysInMonthOrg(oaw_.calYear, oaw_.calMonth);
            }
            return true;
        }
        if (code == NOKIA_KEY_RIGHT) {
            if (oaw_.calSelectedDay < dim) {
                ++oaw_.calSelectedDay;
            } else {
                if (oaw_.calMonth == 11) { ++oaw_.calYear; oaw_.calMonth = 0; }
                else ++oaw_.calMonth;
                oaw_.calSelectedDay = 1;
            }
            return true;
        }
        if (code == NOKIA_KEY_UP) {
            oaw_.calSelectedDay = std::max(1, oaw_.calSelectedDay - 7);
            return true;
        }
        if (code == NOKIA_KEY_DOWN) {
            oaw_.calSelectedDay = std::min(dim, oaw_.calSelectedDay + 7);
            return true;
        }
        if (code == NOKIA_KEY_STAR) {
            if (oaw_.calMonth == 0) { --oaw_.calYear; oaw_.calMonth = 11; }
            else --oaw_.calMonth;
            oaw_.calSelectedDay = std::min(oaw_.calSelectedDay, daysInMonthOrg(oaw_.calYear, oaw_.calMonth));
            return true;
        }
        if (code == NOKIA_KEY_HASH) {
            if (oaw_.calMonth == 11) { ++oaw_.calYear; oaw_.calMonth = 0; }
            else ++oaw_.calMonth;
            oaw_.calSelectedDay = std::min(oaw_.calSelectedDay, daysInMonthOrg(oaw_.calYear, oaw_.calMonth));
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            const std::string iso = formatIsoDate(oaw_.calYear, oaw_.calMonth, oaw_.calSelectedDay);
            openTextInput(TextInputConfig{"Event on " + iso, "", "Title", NokiaInputService::kTypeText, 64, false, false, ""}, [this, iso](const std::string& title) {
                if (title.empty()) return;
                DbCalendarEvent ev;
                ev.title = title;
                ev.dateIso = iso;
                ev.type = "Reminder";
                core_.db_.saveCalendarEvent(ev);
                showToast("Event added");
            });
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::TO_DO_LIST) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        std::vector<DbCalendarEvent> todos;
        for (const auto& ev : core_.db_.listCalendarEvents()) {
            if (ev.type == "Todo") todos.push_back(ev);
        }
        const int32_t count = static_cast<int32_t>(todos.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            auto t = todos[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            t.isDone = !t.isDone;
            core_.db_.saveCalendarEvent(t);
            showToast(t.isDone ? "Completed" : "Reopened", nowMs);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::NOTES_LIST) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        const auto notes = core_.db_.listNotes();
        const int32_t count = static_cast<int32_t>(notes.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT) {
            if (count == 0) {
                oaw_.editingNoteId = 0;
                oaw_.editingNoteTitle.clear();
                oaw_.editingNoteBody.clear();
                oaw_.noteFocusField = 1;
            } else {
                const auto& n = notes[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
                oaw_.editingNoteId = n.id;
                oaw_.editingNoteTitle = n.title;
                oaw_.editingNoteBody = n.body;
                oaw_.noteFocusField = 1;
            }
            navigateToRoute("note_edit");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::NOTE_EDIT) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_UP) { oaw_.noteFocusField = 0; return true; }
        if (code == NOKIA_KEY_DOWN) { oaw_.noteFocusField = 1; return true; }
        if (code == NOKIA_KEY_SELECT) {
            if (oaw_.noteFocusField == 0) {
                openTextInput(TextInputConfig{"Note title", oaw_.editingNoteTitle, "Title", NokiaInputService::kTypeText, 64, false, false, ""}, [this](const std::string& t) {
                    oaw_.editingNoteTitle = t;
                    if (oaw_.editingNoteId > 0 || !oaw_.editingNoteTitle.empty() || !oaw_.editingNoteBody.empty()) {
                        DbNote n{oaw_.editingNoteId, oaw_.editingNoteTitle, oaw_.editingNoteBody, static_cast<int64_t>(lastTickMs_)};
                        oaw_.editingNoteId = core_.db_.saveNote(n);
                    }
                });
            } else {
                openTextInput(TextInputConfig{"Note", oaw_.editingNoteBody, "Write note...", NokiaInputService::kTypeText, 512, true, true, ""}, [this](const std::string& b) {
                    oaw_.editingNoteBody = b;
                    if (oaw_.editingNoteId > 0 || !oaw_.editingNoteTitle.empty() || !oaw_.editingNoteBody.empty()) {
                        DbNote n{oaw_.editingNoteId, oaw_.editingNoteTitle, oaw_.editingNoteBody, static_cast<int64_t>(lastTickMs_)};
                        oaw_.editingNoteId = core_.db_.saveNote(n);
                        showToast("Note saved");
                    }
                });
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CALCULATOR) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        auto clearCalc = [&]() {
            oaw_.calcCurrent = 0.0;
            oaw_.calcPrev = 0.0;
            oaw_.calcInputStr = "0";
            oaw_.calcPendingOp.clear();
            oaw_.calcHasPrev = false;
            oaw_.calcFreshEntry = true;
        };
        if (code == NOKIA_KEY_SOFT_LEFT) {
            if (isLongPress || oaw_.calcInputStr.size() <= 1u) {
                clearCalc();
            } else {
                oaw_.calcInputStr.pop_back();
                if (oaw_.calcInputStr == "-") oaw_.calcInputStr = "0";
                oaw_.calcCurrent = std::strtod(oaw_.calcInputStr.c_str(), nullptr);
            }
            return true;
        }
        if (code >= NOKIA_KEY_NUM_0 && code <= NOKIA_KEY_NUM_9) {
            const char d = static_cast<char>('0' + (code - NOKIA_KEY_NUM_0));
            if (oaw_.calcFreshEntry || oaw_.calcInputStr == "0") {
                oaw_.calcInputStr.assign(1u, d);
                oaw_.calcFreshEntry = false;
            } else if (oaw_.calcInputStr.size() < 14u) {
                oaw_.calcInputStr.push_back(d);
            }
            oaw_.calcCurrent = std::strtod(oaw_.calcInputStr.c_str(), nullptr);
            return true;
        }
        if (code == NOKIA_KEY_STAR) {
            if (oaw_.calcFreshEntry) {
                oaw_.calcInputStr = "0.";
                oaw_.calcFreshEntry = false;
            } else if (oaw_.calcInputStr.find('.') == std::string::npos) {
                oaw_.calcInputStr.push_back('.');
            }
            return true;
        }
        auto applyOp = [&](const std::string& nextOp) {
            if (oaw_.calcHasPrev && !oaw_.calcPendingOp.empty() && !oaw_.calcFreshEntry) {
                oaw_.calcCurrent = NokiaCalculatorService::evaluateBinary(oaw_.calcPrev, oaw_.calcCurrent, oaw_.calcPendingOp);
                oaw_.calcInputStr = NokiaCalculatorService::formatNumber(oaw_.calcCurrent);
            }
            oaw_.calcPrev = oaw_.calcCurrent;
            oaw_.calcPendingOp = nextOp;
            oaw_.calcHasPrev = true;
            oaw_.calcFreshEntry = true;
        };
        if (code == NOKIA_KEY_UP) { applyOp("+"); return true; }
        if (code == NOKIA_KEY_DOWN) { applyOp("-"); return true; }
        if (code == NOKIA_KEY_RIGHT) { applyOp("x"); return true; }
        if (code == NOKIA_KEY_LEFT) { applyOp("/"); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_HASH) {
            if (oaw_.calcHasPrev && !oaw_.calcPendingOp.empty()) {
                oaw_.calcCurrent = NokiaCalculatorService::evaluateBinary(oaw_.calcPrev, oaw_.calcCurrent, oaw_.calcPendingOp);
                oaw_.calcInputStr = NokiaCalculatorService::formatNumber(oaw_.calcCurrent);
                oaw_.calcPendingOp.clear();
                oaw_.calcHasPrev = false;
                oaw_.calcFreshEntry = true;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::COUNTDOWN_TIMER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            const bool canReset = !oaw_.timerRunning && (oaw_.timerRemainMs < static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL);
            if (canReset) {
                oaw_.timerRemainMs = static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL;
                oaw_.timerDone = false;
                showToast("Timer reset", nowMs);
            } else {
                popBackAndSync();
            }
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openTextInput(TextInputConfig{"Minutes", std::to_string(std::max(1, oaw_.timerInitialSec / 60)), "Minutes", NokiaInputService::kTypeNumber, 4, false, false, ""}, [this](const std::string& m) {
                int mins = 5;
                try { mins = std::clamp(std::stoi(m), 1, 999); } catch (...) {}
                oaw_.timerInitialSec = mins * 60;
                oaw_.timerRemainMs = static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL;
                oaw_.timerRunning = false;
                oaw_.timerDone = false;
            });
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            if (oaw_.timerDone || oaw_.timerRemainMs <= 0) {
                oaw_.timerRemainMs = static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL;
                oaw_.timerDone = false;
            }
            oaw_.timerRunning = !oaw_.timerRunning;
            oaw_.timerLastTickMs = nowMs;
            return true;
        }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_RIGHT) {
            if (!oaw_.timerRunning) {
                oaw_.timerInitialSec = std::min(3600, oaw_.timerInitialSec + 60);
                oaw_.timerRemainMs = static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL;
            }
            return true;
        }
        if (code == NOKIA_KEY_DOWN || code == NOKIA_KEY_LEFT) {
            if (!oaw_.timerRunning) {
                oaw_.timerInitialSec = std::max(60, oaw_.timerInitialSec - 60);
                oaw_.timerRemainMs = static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::STOPWATCH) {
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            if (!oaw_.swRunning && oaw_.swElapsedMs > 0) {
                oaw_.swElapsedMs = 0;
                oaw_.swLaps.clear();
                core_.uiEngine_.setItemCount(0);
                core_.uiEngine_.setSelectedIndex(0);
                showToast("Stopwatch reset", nowMs);
            } else {
                popBackAndSync();
            }
            return true;
        }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(static_cast<int32_t>(oaw_.swLaps.size()));
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            oaw_.swRunning = !oaw_.swRunning;
            oaw_.swLastTickMs = nowMs;
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            if ((oaw_.swRunning || oaw_.swElapsedMs > 0) && oaw_.swLaps.size() < 20u) {
                oaw_.swLaps.insert(oaw_.swLaps.begin(), formatSwMs(oaw_.swElapsedMs));
                core_.uiEngine_.setItemCount(static_cast<int32_t>(oaw_.swLaps.size()));
                core_.uiEngine_.setSelectedIndex(0);
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::APPLICATIONS_HOME) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(5); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: oaw_.appCategory = "Games"; navigateToRoute("app_category"); break;
                case 1: oaw_.appCategory = "Apps"; navigateToRoute("app_category"); break;
                case 2: navigateToRoute("j2me_installer"); break;
                case 3: navigateToRoute("permission_manager"); break;
                case 4: navigateToRoute("j2me_compat_report"); break;
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::APP_CATEGORY) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        std::vector<DbJ2meApp> apps;
        for (const auto& a : core_.db_.listJ2meApps()) if (a.category == oaw_.appCategory) apps.push_back(a);
        const int32_t count = static_cast<int32_t>(apps.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& app = apps[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            oaw_.activeAppId = app.id;
            oaw_.activeAppName = app.name;
            if (!app.isBuiltIn || !app.jarName.empty()) {
                if (app.jarName.empty()) {
                    openConfirmDialog("MIDlet Error", "Missing .jar package path.", nullptr);
                    return true;
                }
                auto session = std::make_unique<JarMidletSession>();
                std::string err;
                if (!session->start(app.jarName, app.midletClass, err)) {
                    oaw_.j2meUsingJvm = false;
                    oaw_.j2meError = err;
                    activeJvmSession().reset();
                    openConfirmDialog("MIDlet Error", err, nullptr);
                    return true;
                }
                activeJvmSession() = std::move(session);
                oaw_.j2meUsingJvm = true;
            } else {
                activeJvmSession().reset();
                oaw_.j2meUsingJvm = false;
                oaw_.j2meGameKind = classifyJ2meGameKind(app);
            }
            navigateToRoute("j2me_runner");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::J2ME_INSTALLER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(2); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            pendingPickTarget_ = PendingPickTarget::J2ME_JAR_IMPORT;
            if (core_.hal_.host.request_action != nullptr) {
                core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PICK_FILE, "application/java-archive", "jar");
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::J2ME_COMPAT_REPORT) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            popBackAndSync();
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::J2ME_RUNNER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            if (oaw_.j2meUsingJvm && activeJvmSession()) {
                activeJvmSession()->destroy();
                activeJvmSession().reset();
                oaw_.j2meUsingJvm = false;
            }
            if (!oaw_.activeAppId.empty()) {
                core_.db_.updateJ2meRms(oaw_.activeAppId, "{\"highScore\":" + std::to_string(oaw_.j2meScore) + "}");
            }
            popBackAndSync();
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            oaw_.j2mePaused = !oaw_.j2mePaused;
            return true;
        }
        if (oaw_.j2meUsingJvm && activeJvmSession() && activeJvmSession()->isActive()) {
            activeJvmSession()->sendKey(code);
            oaw_.j2meFrame = activeJvmSession()->frame();
            if (activeJvmSession()->isDestroyed()) {
                activeJvmSession().reset();
                oaw_.j2meUsingJvm = false;
                popBackAndSync();
            }
        } else {
            stepJ2meSimulation(code);
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WEB_BROWSER_VIEW) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_STAR) { navigateToRoute("browser_address_bar"); return true; }
        if (code == NOKIA_KEY_SELECT) {
            if (core_.hal_.host.request_action != nullptr) {
                core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_BROWSER_CMD, "reload", "");
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BOOKMARKS_LIST) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        const std::string folder = (core_.uiEngine_.currentRoute() == "browser_history") ? "History" : "Bookmarks";
        std::vector<DbBookmark> bms;
        for (const auto& b : core_.db_.listBookmarks()) if (b.folder == folder) bms.push_back(b);
        const int32_t count = static_cast<int32_t>(bms.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& bm = bms[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            oaw_.browserUrl = normalizeUrl(bm.url);
            navigateToRoute("web_browser_view");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_DOWNLOADS) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        const auto dls = core_.db_.listBrowserDownloads();
        const int32_t count = static_cast<int32_t>(dls.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_TABS) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        const int32_t count = static_cast<int32_t>(oaw_.browserTabs.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            oaw_.browserActiveTab = idx;
            oaw_.browserTitle = oaw_.browserTabs[static_cast<size_t>(idx)].first;
            oaw_.browserUrl = oaw_.browserTabs[static_cast<size_t>(idx)].second;
            navigateToRoute("web_browser_view");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_PAGE_INFO) {
        if (code == NOKIA_KEY_SOFT_RIGHT || code == NOKIA_KEY_SELECT) { popBackAndSync(); return true; }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_SETTINGS) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(4); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0:
                    oaw_.browserJsEnabled = !oaw_.browserJsEnabled;
                    core_.db_.setSetting("browser_js", oaw_.browserJsEnabled ? "1" : "0");
                    break;
                case 1:
                    oaw_.browserImagesEnabled = !oaw_.browserImagesEnabled;
                    core_.db_.setSetting("browser_img", oaw_.browserImagesEnabled ? "1" : "0");
                    break;
                case 2:
                    oaw_.browserPopupBlock = !oaw_.browserPopupBlock;
                    core_.db_.setSetting("browser_popup", oaw_.browserPopupBlock ? "1" : "0");
                    break;
                case 3:
                    oaw_.browserDesktopMode = !oaw_.browserDesktopMode;
                    core_.db_.setSetting("browser_desktop", oaw_.browserDesktopMode ? "1" : "0");
                    break;
                default: break;
            }
            syncBrowserSettingsToHost();
            return true;
        }
        return true;
    }

    return false;
}

bool NokiaOsRuntime::openOrgAppsWebOptions(NokiaUiScreenId sid) {
    if (sid == NokiaUiScreenId::WORLD_CLOCK) {
        openContextOptions({"Next city", "Previous city"}, [this](int32_t opt) {
            if (opt == 0) oaw_.worldClockIndex = (oaw_.worldClockIndex + 1) % kWorldCityCount;
            else oaw_.worldClockIndex = (oaw_.worldClockIndex - 1 + kWorldCityCount) % kWorldCityCount;
            core_.uiEngine_.setSelectedIndex(oaw_.worldClockIndex);
        });
        return true;
    }
    if (sid == NokiaUiScreenId::ALARM_CLOCK) {
        if (oaw_.alarmViewMode != 0) return true;
        const auto alarms = core_.db_.listAlarms();
        const int32_t sel = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(alarms.size()));
        if (sel >= static_cast<int32_t>(alarms.size())) {
            openContextOptions({"New alarm"}, [this](int32_t) {
                oaw_.alarmEditId = 0;
                oaw_.alarmEditHour24 = 6;
                oaw_.alarmEditMin = 30;
                oaw_.alarmEditRepeatMask = 0x3E;
                oaw_.alarmEditSound = "Beep";
                oaw_.alarmEditVol = 3;
                oaw_.alarmEditSnoozeMin = 5;
                oaw_.alarmEditEnabled = true;
                oaw_.alarmEditVibrate = true;
                oaw_.alarmEditLabel = "Alarm";
                oaw_.alarmEditSeg = 0;
                oaw_.alarmEditDigitBuf.clear();
                oaw_.alarmSettingsSel = 0;
                oaw_.alarmTimeFromSettings = false;
                oaw_.alarmViewMode = 1;
            });
            return true;
        }
        const auto target = alarms[static_cast<size_t>(sel)];
        openContextOptions({target.isEnabled ? "Turn off" : "Turn on", "Edit", "Delete"}, [this, target](int32_t opt) {
            if (opt == 0) {
                DbAlarm copy = target;
                copy.isEnabled = !copy.isEnabled;
                core_.db_.saveAlarm(copy);
                showToast(copy.isEnabled ? "Alarm on" : "Alarm off");
            } else if (opt == 1) {
                oaw_.alarmEditId = target.id;
                parseAlarmTimeHm24(target.timeHm, oaw_.alarmEditHour24, oaw_.alarmEditMin);
                oaw_.alarmEditRepeatMask = target.repeatDaily ? 0x7F : target.repeatDaysMask;
                oaw_.alarmEditSound = target.ringtone.empty() ? "Beep" : target.ringtone;
                oaw_.alarmEditEnabled = target.isEnabled;
                oaw_.alarmEditVibrate = target.vibrate;
                oaw_.alarmEditLabel = target.label.empty() ? "Alarm" : target.label;
                int32_t vol = 3;
                int32_t snz = 5;
                if (core_.db_.isOpen()) {
                    try { vol = std::clamp(std::stoi(core_.db_.getSetting("alarm_vol_" + std::to_string(target.id), "3")), 1, 5); } catch (...) {}
                    try { snz = std::stoi(core_.db_.getSetting("alarm_snooze_" + std::to_string(target.id), "5")); } catch (...) {}
                }
                oaw_.alarmEditVol = vol;
                oaw_.alarmEditSnoozeMin = (snz == 0 || snz == 5 || snz == 10 || snz == 15) ? snz : 5;
                oaw_.alarmEditSeg = 0;
                oaw_.alarmEditDigitBuf.clear();
                oaw_.alarmSettingsSel = 0;
                oaw_.alarmTimeFromSettings = false;
                oaw_.alarmViewMode = 2;
            } else {
                core_.db_.deleteAlarm(target.id);
                const int32_t newCnt = static_cast<int32_t>(core_.db_.listAlarms().size()) + 1;
                oaw_.alarmListSel = std::clamp(oaw_.alarmListSel, 0, newCnt - 1);
                core_.uiEngine_.setItemCount(newCnt);
                core_.uiEngine_.setSelectedIndex(oaw_.alarmListSel);
                showToast("Alarm deleted");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::CALENDAR_MONTH) {
        openContextOptions({"Add event", "Go to To-do", "Next month", "Prev month"}, [this](int32_t opt) {
            if (opt == 0) handleOrgAppsWebKey(NokiaUiScreenId::CALENDAR_MONTH, NOKIA_KEY_SELECT, false, lastTickMs_);
            else if (opt == 1) navigateToRoute("to_do_list");
            else if (opt == 2) handleOrgAppsWebKey(NokiaUiScreenId::CALENDAR_MONTH, NOKIA_KEY_HASH, false, lastTickMs_);
            else handleOrgAppsWebKey(NokiaUiScreenId::CALENDAR_MONTH, NOKIA_KEY_STAR, false, lastTickMs_);
        });
        return true;
    }
    if (sid == NokiaUiScreenId::TO_DO_LIST) {
        openContextOptions({"Add to-do", "Toggle done", "Delete"}, [this](int32_t opt) {
            auto refreshTodos = [this]() {
                int32_t cnt = 0;
                for (const auto& ev : core_.db_.listCalendarEvents()) {
                    if (ev.type == "Todo") ++cnt;
                }
                core_.uiEngine_.setItemCount(cnt);
                core_.uiEngine_.setSelectedIndex(cnt == 0 ? 0 : std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, cnt - 1));
            };
            if (opt == 0) {
                openTextInput(TextInputConfig{"New to-do", "", "Task...", NokiaInputService::kTypeText, 64, false, false, ""}, [this, refreshTodos](const std::string& t) {
                    if (t.empty()) return;
                    DbCalendarEvent ev;
                    ev.title = t;
                    ev.dateIso = formatIsoDate(oaw_.calYear, oaw_.calMonth, oaw_.calSelectedDay);
                    ev.type = "Todo";
                    core_.db_.saveCalendarEvent(ev);
                    refreshTodos();
                });
            } else {
                std::vector<DbCalendarEvent> todos;
                for (const auto& ev : core_.db_.listCalendarEvents()) if (ev.type == "Todo") todos.push_back(ev);
                if (todos.empty()) return;
                const auto& t = todos[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(todos.size()) - 1))];
                if (opt == 1) {
                    auto copy = t;
                    copy.isDone = !copy.isDone;
                    core_.db_.saveCalendarEvent(copy);
                } else {
                    core_.db_.deleteCalendarEvent(t.id);
                    refreshTodos();
                    showToast("Deleted");
                }
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::NOTES_LIST) {
        const bool isEmpty = core_.db_.listNotes().empty();
        const std::vector<std::string> opts = isEmpty
            ? std::vector<std::string>{"New note"}
            : std::vector<std::string>{"New note", "Open", "Delete"};
        openContextOptions(opts, [this](int32_t opt) {
            const auto notes = core_.db_.listNotes();
            if (opt == 0) {
                oaw_.editingNoteId = 0;
                oaw_.editingNoteTitle.clear();
                oaw_.editingNoteBody.clear();
                oaw_.noteFocusField = 1;
                navigateToRoute("note_edit");
            } else if (!notes.empty()) {
                const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(notes.size()) - 1);
                const auto& n = notes[static_cast<size_t>(idx)];
                if (opt == 1) {
                    handleOrgAppsWebKey(NokiaUiScreenId::NOTES_LIST, NOKIA_KEY_SELECT, false, lastTickMs_);
                } else {
                    core_.db_.deleteNote(n.id);
                    const int32_t remaining = std::max(0, static_cast<int32_t>(notes.size()) - 1);
                    core_.uiEngine_.setItemCount(remaining);
                    core_.uiEngine_.setSelectedIndex(remaining == 0 ? 0 : std::min(idx, remaining - 1));
                    showToast("Note deleted");
                }
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::NOTE_EDIT) {
        openContextOptions({"Edit title", "Edit body", "Save & close"}, [this](int32_t opt) {
            if (opt == 0) {
                oaw_.noteFocusField = 0;
                handleOrgAppsWebKey(NokiaUiScreenId::NOTE_EDIT, NOKIA_KEY_SELECT, false, lastTickMs_);
            } else if (opt == 1) {
                oaw_.noteFocusField = 1;
                handleOrgAppsWebKey(NokiaUiScreenId::NOTE_EDIT, NOKIA_KEY_SELECT, false, lastTickMs_);
            } else {
                if (oaw_.editingNoteId > 0 || !oaw_.editingNoteTitle.empty() || !oaw_.editingNoteBody.empty()) {
                    DbNote n{oaw_.editingNoteId, oaw_.editingNoteTitle, oaw_.editingNoteBody, static_cast<int64_t>(lastTickMs_)};
                    oaw_.editingNoteId = core_.db_.saveNote(n);
                    showToast("Saved");
                } else {
                    showToast("Nothing saved");
                }
                popBackAndSync();
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::APPLICATIONS_HOME) {
        handleOrgAppsWebKey(NokiaUiScreenId::APPLICATIONS_HOME, NOKIA_KEY_SELECT, false, lastTickMs_);
        return true;
    }
    if (sid == NokiaUiScreenId::APP_CATEGORY) {
        std::vector<DbJ2meApp> curApps;
        for (const auto& a : core_.db_.listJ2meApps()) if (a.category == oaw_.appCategory) curApps.push_back(a);
        if (curApps.empty()) return true;
        const auto& curApp = curApps[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(curApps.size()) - 1))];
        std::vector<std::string> opts = {"Launch", "Permissions", "Compat. report"};
        if (!curApp.isBuiltIn) {
            opts.push_back("Remove");
        }
        openContextOptions(std::move(opts), [this](int32_t opt) {
            std::vector<DbJ2meApp> apps;
            for (const auto& a : core_.db_.listJ2meApps()) if (a.category == oaw_.appCategory) apps.push_back(a);
            if (apps.empty()) return;
            const auto& app = apps[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(apps.size()) - 1))];
            if (opt == 0) {
                handleOrgAppsWebKey(NokiaUiScreenId::APP_CATEGORY, NOKIA_KEY_SELECT, false, lastTickMs_);
            } else if (opt == 1) {
                sc_.selectedPermAppId = app.id;
                sc_.selectedPermAppName = app.name;
                navigateToRoute("app_permission_detail");
            } else if (opt == 2) {
                oaw_.activeAppId = app.id;
                oaw_.activeAppName = app.name;
                navigateToRoute("j2me_compat_report");
            } else if (!app.isBuiltIn) {
                core_.db_.deleteJ2meApp(app.id);
                const int32_t rem = std::max<int32_t>(0, static_cast<int32_t>(apps.size()) - 1);
                core_.uiEngine_.setItemCount(rem);
                core_.uiEngine_.setSelectedIndex(rem == 0 ? 0 : std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, rem - 1));
                showToast("Removed");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::WEB_BROWSER_VIEW) {
        openContextOptions({"Go to address", "Add bookmark", "Back (page)", "Reload", "Page info", "Tabs"}, [this](int32_t opt) {
            if (opt == 0) {
                navigateToRoute("browser_address_bar");
            } else if (opt == 1) {
                DbBookmark bm;
                bm.title = oaw_.browserTitle.empty() ? oaw_.browserUrl : oaw_.browserTitle;
                bm.url = oaw_.browserUrl;
                bm.folder = "Bookmarks";
                bm.createdAt = static_cast<int64_t>(lastTickMs_);
                core_.db_.insertBookmark(bm);
                showToast("Bookmark added");
            } else if (opt == 2) {
                if (core_.hal_.host.request_action != nullptr) {
                    core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_BROWSER_CMD, "back", "");
                }
            } else if (opt == 3) {
                if (core_.hal_.host.request_action != nullptr) {
                    core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_BROWSER_CMD, "reload", "");
                }
            } else if (opt == 4) {
                navigateToRoute("browser_page_info");
            } else {
                navigateToRoute("browser_tabs");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::BOOKMARKS_LIST) {
        const bool isHist = (core_.uiEngine_.currentRoute() == "browser_history");
        openContextOptions({isHist ? "Open" : "Add bookmark", "Open URL", "Clear list"}, [this, isHist](int32_t opt) {
            if (opt == 0 && !isHist) {
                openTextInput(TextInputConfig{"Bookmark URL", "https://", "https://...", NokiaInputService::kTypeUrl, 256, false, false, ""}, [this](const std::string& url) {
                    if (url.empty()) return;
                    DbBookmark bm;
                    bm.title = url;
                    bm.url = normalizeUrl(url);
                    bm.folder = "Bookmarks";
                    bm.createdAt = static_cast<int64_t>(lastTickMs_);
                    core_.db_.insertBookmark(bm);
                    int32_t cnt = 0;
                    for (const auto& b : core_.db_.listBookmarks()) if (b.folder == "Bookmarks") ++cnt;
                    core_.uiEngine_.setItemCount(cnt);
                    showToast("Bookmark saved");
                });
            } else if (opt == 1 || (opt == 0 && isHist)) {
                handleOrgAppsWebKey(NokiaUiScreenId::BOOKMARKS_LIST, NOKIA_KEY_SELECT, false, lastTickMs_);
            } else {
                core_.db_.clearBookmarksFolder(isHist ? "History" : "Bookmarks");
                core_.uiEngine_.setItemCount(0);
                core_.uiEngine_.setSelectedIndex(0);
                showToast("Cleared");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::BROWSER_TABS) {
        openContextOptions({"New tab", "Close tab"}, [this](int32_t opt) {
            if (opt == 0) {
                oaw_.browserTabs.emplace_back("New tab", "https://en.m.wikipedia.org");
                oaw_.browserActiveTab = static_cast<int32_t>(oaw_.browserTabs.size()) - 1;
                core_.uiEngine_.setItemCount(static_cast<int32_t>(oaw_.browserTabs.size()));
            } else if (oaw_.browserTabs.size() > 1u) {
                const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(oaw_.browserTabs.size()) - 1);
                oaw_.browserTabs.erase(oaw_.browserTabs.begin() + idx);
                oaw_.browserActiveTab = std::clamp(oaw_.browserActiveTab, 0, static_cast<int32_t>(oaw_.browserTabs.size()) - 1);
                core_.uiEngine_.setItemCount(static_cast<int32_t>(oaw_.browserTabs.size()));
            }
        });
        return true;
    }
    return false;
}

bool NokiaOsRuntime::renderOrgAppsWebScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const {
    if (sid == NokiaUiScreenId::ORGANISER_HOME || sid == NokiaUiScreenId::WEB_HOME) {
        return false; // Static mode 0 in NokiaFramebufferRenderer
    }

    if (sid == NokiaUiScreenId::WORLD_CLOCK) {
        out.mode = 3;
        out.heroDarkSurface = false;
        out.headerTitle = "World clock";
        out.heroStatus = "WORLD_CLOCK";
        const int32_t idx = std::clamp(oaw_.worldClockIndex, 0, kWorldCityCount - 1);
        const int64_t epochMs = (core_.hal_.timer.epoch_ms != nullptr)
            ? static_cast<int64_t>(core_.hal_.timer.epoch_ms(core_.hal_.user_ctx))
            : 0;
        std::string dayDiff;
        const std::string localTime = formatWorldCityTime(epochMs, kWorldCities[idx].offsetMin, dayDiff);
        out.heroValue = localTime;
        out.heroSub = kWorldCities[idx].name;
        out.bodyText = dayDiff + "  " + kWorldCities[idx].utcLabel;
        out.selectedIndex = idx;
        out.activeRowIndex = kWorldCityCount;
        for (int32_t i = 0; i < kWorldCityCount; ++i) {
            out.rowLabels.push_back(kWorldCities[i].name);
            out.rowValues.push_back(std::to_string(kWorldCities[i].mapXPermille) + "," + std::to_string(kWorldCities[i].mapYPermille));
        }
        out.softLeft = "Options";
        out.softCenter = "Next";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::ALARM_CLOCK) {
        out.mode = 3;
        out.heroDarkSurface = false;
        if (oaw_.alarmViewMode == 0) {
            const auto alarms = core_.db_.listAlarms();
            out.headerTitle = "Alarms";
            out.heroStatus = "ALARM_LIST";
            for (const auto& a : alarms) {
                int32_t hh = 6, mm = 30;
                parseAlarmTimeHm24(a.timeHm, hh, mm);
                out.rowLabels.push_back(formatAlarmTime12h(hh, mm));
                const std::string rep = alarmRepeatLabel(a.repeatDaysMask, a.repeatDaily);
                const std::string snd = a.ringtone.empty() ? "Beep" : a.ringtone;
                out.rowSubtitles.push_back(rep + ", " + snd);
                out.rowValues.push_back(a.isEnabled ? "On" : "Off");
            }
            out.rowLabels.push_back("+ New alarm");
            out.rowSubtitles.push_back("");
            out.rowValues.push_back("");
            const int32_t sel = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(alarms.size()));
            out.selectedIndex = sel;
            out.softLeft = "Options";
            out.softCenter = (sel == static_cast<int32_t>(alarms.size())) ? "Add" : "Edit";
            out.softRight = "Back";
            return true;
        }
        if (oaw_.alarmViewMode == 1) {
            const bool pm = (oaw_.alarmEditHour24 >= 12);
            int32_t h12 = oaw_.alarmEditHour24 % 12;
            if (h12 == 0) h12 = 12;
            char hbuf[8]{};
            char mbuf[8]{};
            std::snprintf(hbuf, sizeof(hbuf), "%02d", h12);
            std::snprintf(mbuf, sizeof(mbuf), "%02d", std::clamp(oaw_.alarmEditMin, 0, 59));
            out.headerTitle = "Set time";
            out.heroStatus = "ALARM_SET_TIME";
            out.heroValue = hbuf;
            out.heroSub = mbuf;
            out.bodyText = pm ? "PM" : "AM";
            out.selectedIndex = std::clamp(oaw_.alarmEditSeg, 0, 2);
            out.softLeft = "Back";
            out.softCenter = (oaw_.alarmEditSeg == 2) ? "Done" : "Next";
            out.softRight = "Clear";
            return true;
        }
        if (oaw_.alarmViewMode == 3) {
            // Repeat sub-screen: Save (LEFT) | Select/Toggle (CENTER) | Back (RIGHT)
            out.headerTitle = "Repeat";
            out.heroStatus = "ALARM_REPEAT";
            out.heroBars = (oaw_.alarmRepeatDraftMask & 0x7F);
            out.heroProgress = std::clamp(oaw_.alarmRepeatDayIdx, 0, 6);
            out.selectedIndex = std::clamp(oaw_.alarmRepeatRowSel, 0, 2);
            out.heroSub = alarmRepeatLabel(oaw_.alarmRepeatDraftMask, oaw_.alarmRepeatDraftMask == 0x7F);
            out.softLeft = "Save";
            out.softCenter = (oaw_.alarmRepeatRowSel == 2) ? "Toggle" : "Select";
            out.softRight = "Back";
            return true;
        }
        // alarmViewMode == 2: Alarm settings
        out.headerTitle = "Alarm settings";
        out.heroStatus = "ALARM_SETTINGS";
        const std::string snzStr = (oaw_.alarmEditSnoozeMin <= 0) ? "Off" : (std::to_string(oaw_.alarmEditSnoozeMin) + " min");
        out.rowLabels = {"Time", "Repeat", "Sound", "Volume", "Snooze", "Vibration"};
        out.rowSubtitles = {
            formatAlarmTime12h(oaw_.alarmEditHour24, oaw_.alarmEditMin),
            alarmRepeatLabel(oaw_.alarmEditRepeatMask, oaw_.alarmEditRepeatMask == 0x7F),
            oaw_.alarmEditSound.empty() ? "Beep" : oaw_.alarmEditSound,
            "",
            "",
            ""
        };
        out.rowValues = {"", "", "", std::to_string(std::clamp(oaw_.alarmEditVol, 1, 5)), snzStr, oaw_.alarmEditVibrate ? "On" : "Off"};
        out.heroBars = std::clamp(oaw_.alarmEditVol, 1, 5);
        out.selectedIndex = std::clamp(oaw_.alarmSettingsSel, 0, 5);
        out.softLeft = "Save";
        out.softCenter = (out.selectedIndex == 0 || out.selectedIndex == 1) ? "Open" : "Change";
        out.softRight = "Cancel";
        return true;
    }

    if (sid == NokiaUiScreenId::CALENDAR_MONTH) {
        out.mode = 5;
        out.headerTitle = monthYearTitle(oaw_.calYear, oaw_.calMonth);
        out.calYear = oaw_.calYear;
        out.calMonth = oaw_.calMonth;
        out.calSelectedDay = oaw_.calSelectedDay;
        out.calTodayDay = oaw_.calTodayDay;
        uint32_t mask = 0u;
        const std::string selIso = formatIsoDate(oaw_.calYear, oaw_.calMonth, oaw_.calSelectedDay);
        char prefix[16]{};
        std::snprintf(prefix, sizeof(prefix), "%04d-%02d-", oaw_.calYear, oaw_.calMonth + 1);
        for (const auto& ev : core_.db_.listCalendarEvents()) {
            if (ev.dateIso.rfind(prefix, 0) == 0 && ev.dateIso.size() >= 10u) {
                const int d = std::atoi(ev.dateIso.c_str() + 8);
                if (d >= 1 && d <= 31) mask |= (1u << (d - 1));
            }
            if (ev.dateIso == selIso) {
                out.rowLabels.push_back(ev.title);
                out.rowValues.push_back(ev.timeHm);
            }
        }
        out.calEventMask = mask;
        return true;
    }

    if (sid == NokiaUiScreenId::TO_DO_LIST) {
        std::vector<DbCalendarEvent> todos;
        for (const auto& ev : core_.db_.listCalendarEvents()) if (ev.type == "Todo") todos.push_back(ev);
        out.headerTitle = "To-do list";
        if (todos.empty()) {
            out.mode = 2;
            out.bodyText = "No to-do items.\nSelect Options -> Add to-do.";
        } else {
            out.mode = 1;
            for (const auto& t : todos) {
                out.rowLabels.push_back(t.title);
                out.rowValues.push_back(t.isDone ? "Done" : "Pending");
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::NOTES_LIST) {
        const auto notes = core_.db_.listNotes();
        out.headerTitle = "Notes";
        out.softLeft = "Options";
        out.softRight = "Back";
        if (notes.empty()) {
            out.mode = 3;
            out.heroDarkSurface = false;
            out.heroStatus = "NOTES_EMPTY";
            out.heroValue = "No notes";
            out.heroSub = "Create new one";
            out.softCenter = "New";
        } else {
            out.mode = 1;
            out.softCenter = "Open";
            for (const auto& n : notes) {
                out.rowLabels.push_back(n.title.empty() ? "Untitled" : n.title);
                out.rowValues.push_back(std::to_string(n.body.size()) + " ch");
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::NOTE_EDIT) {
        out.mode = 3;
        out.headerTitle = oaw_.editingNoteId == 0 ? "New note" : "Edit note";
        out.heroStatus = (oaw_.noteFocusField == 0) ? "NOTE_EDIT_TITLE" : "NOTE_EDIT_BODY";
        out.heroValue = oaw_.editingNoteTitle;
        out.bodyText = oaw_.editingNoteBody;
        out.softLeft = "Options";
        out.softCenter = "Edit";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::CALCULATOR) {
        out.mode = 4;
        out.headerTitle = "Calculator";
        out.heroValue = oaw_.calcInputStr;
        out.heroStatus = oaw_.calcPendingOp;
        if (oaw_.calcHasPrev && !oaw_.calcPendingOp.empty()) {
            out.heroSub = NokiaCalculatorService::formatNumber(oaw_.calcPrev) + " " + oaw_.calcPendingOp;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::COUNTDOWN_TIMER) {
        out.mode = 3;
        out.headerTitle = "Timer";
        out.heroStatus = oaw_.timerDone ? "DONE" : (oaw_.timerRunning ? "RUNNING" : "READY");
        out.heroValue = formatMmSsOrg(static_cast<uint64_t>(std::max<int64_t>(0, oaw_.timerRemainMs)));
        const int64_t initMs = static_cast<int64_t>(std::max(1, oaw_.timerInitialSec)) * 1000LL;
        out.heroProgress = static_cast<int32_t>(std::clamp<int64_t>((oaw_.timerRemainMs * 100LL) / initMs, 0LL, 100LL));
        out.heroSub = "Up/Down +/-1 min";
        const bool canReset = !oaw_.timerRunning && (oaw_.timerRemainMs < static_cast<int64_t>(oaw_.timerInitialSec) * 1000LL);
        out.softLeft = "Set";
        out.softCenter = oaw_.timerRunning ? "Pause" : "Start";
        out.softRight = canReset ? "Reset" : "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::STOPWATCH) {
        out.mode = 3;
        out.headerTitle = "Stopwatch";
        out.heroStatus = oaw_.swRunning ? "RUNNING" : "READY";
        out.heroValue = formatSwMs(oaw_.swElapsedMs);
        out.heroSub = oaw_.swRunning ? "Running" : "Stopped";
        for (size_t i = 0; i < oaw_.swLaps.size(); ++i) {
            out.rowLabels.push_back("Lap " + std::to_string(oaw_.swLaps.size() - i));
            out.rowValues.push_back(oaw_.swLaps[i]);
        }
        out.softLeft = (oaw_.swRunning || oaw_.swElapsedMs > 0) ? "Lap" : "";
        out.softCenter = oaw_.swRunning ? "Stop" : "Start";
        out.softRight = (!oaw_.swRunning && oaw_.swElapsedMs > 0) ? "Reset" : "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::APPLICATIONS_HOME) {
        out.mode = 1;
        out.headerTitle = "Apps & Games";
        out.showChevrons = true;
        out.rowLabels = {"Games", "Apps", "Install JAR", "Java permissions", "Compatibility"};
        out.rowIcons = {
            static_cast<int32_t>(NokiaRowIcon::APP_GAME),
            static_cast<int32_t>(NokiaRowIcon::APP_JAVA),
            static_cast<int32_t>(NokiaRowIcon::FILE_JAVA_CUP),
            static_cast<int32_t>(NokiaRowIcon::SET_PERMISSIONS),
            static_cast<int32_t>(NokiaRowIcon::SET_DEVICE_INFO)
        };
        return true;
    }

    if (sid == NokiaUiScreenId::APP_CATEGORY) {
        out.headerTitle = oaw_.appCategory;
        std::vector<DbJ2meApp> apps;
        for (const auto& a : core_.db_.listJ2meApps()) if (a.category == oaw_.appCategory) apps.push_back(a);
        if (apps.empty()) {
            out.mode = 2;
            out.bodyText = "No Java applications in this category.";
        } else {
            out.mode = 1;
            for (const auto& a : apps) {
                out.rowLabels.push_back(a.name);
                out.rowValues.push_back(a.version);
                out.rowIcons.push_back(static_cast<int32_t>(oaw_.appCategory == "Games" ? NokiaRowIcon::APP_GAME : NokiaRowIcon::APP_JAVA));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::J2ME_INSTALLER) {
        out.mode = 1;
        out.headerTitle = "JAR Installer";
        out.rowLabels = {"Pick .jar file from host", "Check 32 MB limit"};
        out.rowValues = {"File picker", "OK"};
        return true;
    }

    if (sid == NokiaUiScreenId::J2ME_COMPAT_REPORT) {
        out.mode = 2;
        out.headerTitle = "Compatibility";
        out.bodyText = oaw_.compatReportText;
        return true;
    }

    if (sid == NokiaUiScreenId::J2ME_RUNNER) {
        out.mode = 7;
        out.headerTitle = oaw_.activeAppName;
        out.j2mePixels = oaw_.j2meFrame.empty() ? nullptr : oaw_.j2meFrame.data();
        out.j2meStridePx = 128;
        out.j2meWidth = 128;
        out.j2meHeight = 160;
        out.j2meTargetW = 128;
        out.j2meTargetH = 160;
        out.j2meTick = oaw_.j2meTickCount;
        out.softLeft = oaw_.j2mePaused ? "Resume" : "Pause";
        out.softCenter = "Action";
        out.softRight = "Exit";
        return true;
    }

    if (sid == NokiaUiScreenId::WEB_BROWSER_VIEW) {
        out.mode = 3;
        out.heroStatus = "BROWSER_HUD";
        out.headerTitle = oaw_.browserTitle.empty() ? "Internet" : oaw_.browserTitle;
        out.heroValue = oaw_.browserUrl;
        out.heroProgress = oaw_.browserProgressPct;
        out.softLeft = "Options";
        out.softCenter = "Reload";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::BOOKMARKS_LIST) {
        const std::string folder = (core_.uiEngine_.currentRoute() == "browser_history") ? "History" : "Bookmarks";
        std::vector<DbBookmark> bms;
        for (const auto& b : core_.db_.listBookmarks()) if (b.folder == folder) bms.push_back(b);
        out.headerTitle = folder;
        if (bms.empty()) {
            out.mode = 2;
            out.bodyText = (folder == "History") ? "No browsing history." : "No bookmarks saved.";
        } else {
            out.mode = 1;
            for (const auto& b : bms) {
                out.rowLabels.push_back(b.title.empty() ? b.url : b.title);
                out.rowValues.push_back(b.url);
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_DOWNLOADS) {
        const auto dls = core_.db_.listBrowserDownloads();
        out.headerTitle = "Downloads";
        if (dls.empty()) {
            out.mode = 2;
            out.bodyText = "No downloads yet.";
        } else {
            out.mode = 1;
            for (const auto& d : dls) {
                out.rowLabels.push_back(d.fileName);
                out.rowValues.push_back(d.status + " " + std::to_string(d.progressPercent) + "%");
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_TABS) {
        out.mode = 1;
        out.headerTitle = "Tabs";
        out.showRadioDots = true;
        out.activeRowIndex = oaw_.browserActiveTab;
        for (const auto& t : oaw_.browserTabs) {
            out.rowLabels.push_back(t.first);
            out.rowValues.push_back(t.second);
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_PAGE_INFO) {
        out.mode = 2;
        out.headerTitle = "Page info";
        out.bodyText = "Title: " + oaw_.browserTitle + "\nURL: " + oaw_.browserUrl +
                       "\nJS: " + (oaw_.browserJsEnabled ? "On" : "Off") +
                       "\nImages: " + (oaw_.browserImagesEnabled ? "On" : "Off");
        return true;
    }

    if (sid == NokiaUiScreenId::BROWSER_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Browser set.";
        out.rowLabels = {"JavaScript", "Load images", "Block pop-ups", "Desktop mode"};
        out.rowValues = {
            oaw_.browserJsEnabled ? "On" : "Off",
            oaw_.browserImagesEnabled ? "On" : "Off",
            oaw_.browserPopupBlock ? "On" : "Off",
            oaw_.browserDesktopMode ? "On" : "Off"
        };
        return true;
    }

    return false;
}

} // namespace nokia
