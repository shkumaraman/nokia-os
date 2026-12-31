#ifndef NOKIA_FONT_ENGINE_HPP
#define NOKIA_FONT_ENGINE_HPP

#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace nokia {

enum class NokiaFontScript : uint8_t {
    LATIN = 0,
    DEVANAGARI = 1,
    BENGALI = 2,
    GURMUKHI = 3,
    GUJARATI = 4,
    ORIYA = 5,
    TAMIL = 6,
    TELUGU = 7,
    KANNADA = 8,
    MALAYALAM = 9,
    OL_CHIKI = 10,
    ARABIC = 11,
    COUNT = 12
};

struct NokiaShapedGlyph {
    NokiaFontScript script = NokiaFontScript::LATIN;
    int32_t glyphIndex = 0;
    uint32_t codepoint = 0;
    int32_t advanceX = 0;
    int32_t offsetX = 0;
    int32_t offsetY = 0;
    bool isCombining = false;
    bool isFallbackAscii = false;
};

struct NokiaGlyphBitmap {
    int32_t width = 0;
    int32_t height = 0;
    int32_t xoff = 0;
    int32_t yoff = 0;
    int32_t advanceX = 0;
    std::vector<uint8_t> alpha; // width * height coverage (0..255)
};

/**
 * Pure C++20 multi-script TrueType font engine & OpenType shaper.
 * Covers all 26 Nokia OS languages (including all 22 Eighth Schedule Indian languages
 * and RTL Arabic/Urdu/Kashmiri/Sindhi scripts) using bundled Noto Sans TTF fonts.
 * Completely independent of Android/Java Canvas APIs — runs identically on Linux and Android.
 */
class NokiaFontEngine {
public:
    static NokiaFontEngine& instance();

    static uint32_t decodeUtf8(std::string_view str, size_t& pos) noexcept;
    static size_t utf8Length(std::string_view str) noexcept;
    static bool isRtlCodepoint(uint32_t cp) noexcept;
    static bool isCombiningCodepoint(uint32_t cp) noexcept;
    static bool isIndicPreBaseVowel(uint32_t cp) noexcept;
    static NokiaFontScript scriptForCodepoint(uint32_t cp) noexcept;
    static const char* fontFileName(NokiaFontScript script) noexcept;

    bool loadFontFromMemory(NokiaFontScript script, const uint8_t* data, size_t size);
    bool loadFontFromFile(NokiaFontScript script, const std::string& path);
    size_t loadFontsFromDirectory(const std::string& dirPath);

    [[nodiscard]] bool hasAnyFontLoaded() const noexcept;
    [[nodiscard]] bool hasFont(NokiaFontScript script) const noexcept;
    [[nodiscard]] size_t loadedFontCount() const noexcept;
    void clear();

    /* Shapes a single line of UTF-8 text into positioned glyphs (Indic GSUB + pre-base reorder + Arabic joining + RTL BiDi). */
    std::vector<NokiaShapedGlyph> shapeText(
        std::string_view utf8,
        int32_t pixelHeight,
        bool preferRtl = false
    ) const;

    int32_t measureTextWidth(
        std::string_view utf8,
        int32_t pixelHeight,
        bool preferRtl = false
    ) const;

    std::string clipUtf8ToWidth(
        std::string_view utf8,
        int32_t maxWidthPx,
        int32_t pixelHeight,
        bool preferRtl = false
    ) const;

    const NokiaGlyphBitmap* getGlyphBitmap(
        NokiaFontScript script,
        int32_t glyphIndex,
        int32_t pixelHeight
    ) const;

    int32_t getLineAscent(NokiaFontScript script, int32_t pixelHeight) const;

    /* For testing / diagnostics */
    static std::vector<uint32_t> applyArabicJoining(const std::vector<uint32_t>& cps);
    static std::vector<uint32_t> reorderIndicPreBase(const std::vector<uint32_t>& cps);

private:
    NokiaFontEngine();
    ~NokiaFontEngine();
    NokiaFontEngine(const NokiaFontEngine&) = delete;
    NokiaFontEngine& operator=(const NokiaFontEngine&) = delete;

    struct Impl;
    Impl* impl_ = nullptr;
};

} // namespace nokia

#endif // NOKIA_FONT_ENGINE_HPP
