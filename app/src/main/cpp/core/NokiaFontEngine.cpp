#include "NokiaFontEngine.hpp"
#include "NokiaGpos.hpp"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <fstream>
#include <mutex>
#include <unordered_map>
#include <unordered_set>

#if defined(__clang__)
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wunused-function"
#pragma clang diagnostic ignored "-Wsign-compare"
#pragma clang diagnostic ignored "-Wmissing-field-initializers"
#pragma clang diagnostic ignored "-Wpedantic"
#elif defined(__GNUC__)
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wunused-function"
#pragma GCC diagnostic ignored "-Wsign-compare"
#pragma GCC diagnostic ignored "-Wmissing-field-initializers"
#pragma GCC diagnostic ignored "-Wpedantic"
#endif

#define STB_TRUETYPE_IMPLEMENTATION
#include "../third_party/stb_truetype.h"

#if defined(__clang__)
#pragma clang diagnostic pop
#elif defined(__GNUC__)
#pragma GCC diagnostic pop
#endif

namespace nokia {

namespace {

constexpr size_t kScriptCount = static_cast<size_t>(NokiaFontScript::COUNT);
constexpr size_t kMaxGlyphCacheEntries = 2048u;
constexpr size_t kMaxFontBytes = 8u * 1024u * 1024u;

uint16_t be16(const uint8_t* p) noexcept {
    return static_cast<uint16_t>((static_cast<uint16_t>(p[0]) << 8u) | static_cast<uint16_t>(p[1]));
}

int16_t beS16(const uint8_t* p) noexcept {
    return static_cast<int16_t>(be16(p));
}

uint32_t be32(const uint8_t* p) noexcept {
    return (static_cast<uint32_t>(p[0]) << 24u) |
           (static_cast<uint32_t>(p[1]) << 16u) |
           (static_cast<uint32_t>(p[2]) << 8u) |
           static_cast<uint32_t>(p[3]);
}

bool inRange(size_t offset, size_t len, size_t total) noexcept {
    return offset <= total && len <= (total - offset);
}

// ==================== Minimal Bounds-Checked OpenType GSUB Shaper ====================

struct GsubLookup {
    uint16_t type = 0;
    std::vector<size_t> subtableOffsets;
};

struct GsubData {
    std::vector<uint8_t> table;
    std::vector<GsubLookup> lookups;
    std::vector<uint16_t> indicOrderedLookups;
    std::vector<uint16_t> arabicOrderedLookups;
    std::vector<uint16_t> arabicInitLookups;
    std::vector<uint16_t> arabicMediLookups;
    std::vector<uint16_t> arabicFinaLookups;

    void clear() {
        table.clear();
        lookups.clear();
        indicOrderedLookups.clear();
        arabicOrderedLookups.clear();
        arabicInitLookups.clear();
        arabicMediLookups.clear();
        arabicFinaLookups.clear();
    }

    static bool tagEquals(const uint8_t* t, const char* ref) noexcept {
        return t[0] == static_cast<uint8_t>(ref[0]) &&
               t[1] == static_cast<uint8_t>(ref[1]) &&
               t[2] == static_cast<uint8_t>(ref[2]) &&
               t[3] == static_cast<uint8_t>(ref[3]);
    }

    static int32_t findCoverageIndex(const std::vector<uint8_t>& buf, size_t covOff, uint16_t glyph) noexcept {
        if (!inRange(covOff, 4u, buf.size())) return -1;
        const uint16_t fmt = be16(buf.data() + covOff);
        if (fmt == 1u) {
            const uint16_t count = be16(buf.data() + covOff + 2u);
            if (!inRange(covOff + 4u, static_cast<size_t>(count) * 2u, buf.size())) return -1;
            int32_t lo = 0, hi = static_cast<int32_t>(count) - 1;
            while (lo <= hi) {
                const int32_t mid = (lo + hi) / 2;
                const uint16_t g = be16(buf.data() + covOff + 4u + static_cast<size_t>(mid) * 2u);
                if (g == glyph) return mid;
                if (g < glyph) lo = mid + 1;
                else hi = mid - 1;
            }
            return -1;
        }
        if (fmt == 2u) {
            const uint16_t rangeCount = be16(buf.data() + covOff + 2u);
            if (!inRange(covOff + 4u, static_cast<size_t>(rangeCount) * 6u, buf.size())) return -1;
            for (uint16_t i = 0; i < rangeCount; ++i) {
                const uint8_t* r = buf.data() + covOff + 4u + static_cast<size_t>(i) * 6u;
                const uint16_t startG = be16(r);
                const uint16_t endG = be16(r + 2u);
                const uint16_t startIdx = be16(r + 4u);
                if (glyph >= startG && glyph <= endG) {
                    return static_cast<int32_t>(startIdx + (glyph - startG));
                }
            }
        }
        return -1;
    }

    bool parseFromFont(const uint8_t* fontBytes, size_t fontSize) {
        clear();
        if (!fontBytes || fontSize < 12u) return false;
        const uint16_t numTables = be16(fontBytes + 4u);
        if (!inRange(12u, static_cast<size_t>(numTables) * 16u, fontSize)) return false;
        size_t gsubOff = 0, gsubLen = 0;
        for (uint16_t i = 0; i < numTables; ++i) {
            const uint8_t* rec = fontBytes + 12u + static_cast<size_t>(i) * 16u;
            if (tagEquals(rec, "GSUB")) {
                gsubOff = be32(rec + 8u);
                gsubLen = be32(rec + 12u);
                break;
            }
        }
        if (gsubOff == 0 || gsubLen < 10u || !inRange(gsubOff, gsubLen, fontSize)) return false;
        table.assign(fontBytes + gsubOff, fontBytes + gsubOff + gsubLen);

        const uint16_t featListOff = be16(table.data() + 6u);
        const uint16_t lookupListOff = be16(table.data() + 8u);
        if (!inRange(lookupListOff, 2u, table.size()) || !inRange(featListOff, 2u, table.size())) return false;

        // Parse lookup list
        const uint16_t lookupCount = be16(table.data() + lookupListOff);
        if (!inRange(lookupListOff + 2u, static_cast<size_t>(lookupCount) * 2u, table.size())) return false;
        lookups.resize(lookupCount);
        for (uint16_t i = 0; i < lookupCount; ++i) {
            const uint16_t rel = be16(table.data() + lookupListOff + 2u + static_cast<size_t>(i) * 2u);
            const size_t loff = lookupListOff + rel;
            if (!inRange(loff, 6u, table.size())) continue;
            uint16_t ltype = be16(table.data() + loff);
            const uint16_t subCount = be16(table.data() + loff + 4u);
            if (!inRange(loff + 6u, static_cast<size_t>(subCount) * 2u, table.size())) continue;
            lookups[i].type = ltype;
            for (uint16_t s = 0; s < subCount; ++s) {
                const uint16_t sRel = be16(table.data() + loff + 6u + static_cast<size_t>(s) * 2u);
                size_t soff = loff + sRel;
                if (ltype == 7u) {
                    // ExtensionSubst format 1
                    if (!inRange(soff, 8u, table.size())) continue;
                    const uint16_t extFmt = be16(table.data() + soff);
                    if (extFmt != 1u) continue;
                    const uint16_t extType = be16(table.data() + soff + 2u);
                    const uint32_t extOff = be32(table.data() + soff + 4u);
                    if (extOff >= table.size() - soff) continue;
                    lookups[i].type = extType;
                    soff += extOff;
                }
                if (soff < table.size()) {
                    lookups[i].subtableOffsets.push_back(soff);
                }
            }
        }

        // Collect feature lookups in canonical Indic & Arabic order
        const uint16_t featCount = be16(table.data() + featListOff);
        if (!inRange(featListOff + 2u, static_cast<size_t>(featCount) * 6u, table.size())) return true;
        std::unordered_set<uint16_t> seenIndic;
        std::unordered_set<uint16_t> seenArabic;

        static constexpr const char* kIndicFeats[] = {
            "rphf", "rkrf", "half", "blwf", "pstf", "vatu", "cjct", "pres", "abvs", "blws", "psts", "rlig", "liga"
        };
        static constexpr const char* kArabicFeats[] = {
            "init", "medi", "fina", "isol", "rlig", "liga"
        };

        auto collect = [&](const char* targetTag, std::vector<uint16_t>& outList, std::unordered_set<uint16_t>& seen) {
            for (uint16_t f = 0; f < featCount; ++f) {
                const uint8_t* rec = table.data() + featListOff + 2u + static_cast<size_t>(f) * 6u;
                if (!tagEquals(rec, targetTag)) continue;
                const size_t fOff = featListOff + be16(rec + 4u);
                if (!inRange(fOff, 4u, table.size())) continue;
                const uint16_t lCount = be16(table.data() + fOff + 2u);
                if (!inRange(fOff + 4u, static_cast<size_t>(lCount) * 2u, table.size())) continue;
                for (uint16_t k = 0; k < lCount; ++k) {
                    const uint16_t idx = be16(table.data() + fOff + 4u + static_cast<size_t>(k) * 2u);
                    if (idx < lookups.size() && seen.insert(idx).second) {
                        outList.push_back(idx);
                    }
                }
            }
        };

        for (const char* tag : kIndicFeats) collect(tag, indicOrderedLookups, seenIndic);
        for (const char* tag : kArabicFeats) collect(tag, arabicOrderedLookups, seenArabic);
        std::unordered_set<uint16_t> seenInit, seenMedi, seenFina;
        collect("init", arabicInitLookups, seenInit);
        collect("medi", arabicMediLookups, seenMedi);
        collect("fina", arabicFinaLookups, seenFina);
        return true;
    }

    uint16_t applySingleLookupForGlyph(uint16_t gid, const std::vector<uint16_t>& order) const noexcept {
        if (table.empty() || order.empty()) return gid;
        for (uint16_t lIdx : order) {
            if (lIdx >= lookups.size()) continue;
            const auto& lk = lookups[lIdx];
            if (lk.type != 1u) continue;
            for (size_t soff : lk.subtableOffsets) {
                if (!inRange(soff, 6u, table.size())) continue;
                const uint16_t fmt = be16(table.data() + soff);
                const uint16_t covRel = be16(table.data() + soff + 2u);
                const int32_t covIdx = findCoverageIndex(table, soff + covRel, gid);
                if (covIdx < 0) continue;
                if (fmt == 1u) {
                    const int16_t delta = beS16(table.data() + soff + 4u);
                    return static_cast<uint16_t>(static_cast<int32_t>(gid) + delta);
                }
                if (fmt == 2u) {
                    const uint16_t gCount = be16(table.data() + soff + 4u);
                    if (covIdx < static_cast<int32_t>(gCount) &&
                        inRange(soff + 6u + static_cast<size_t>(covIdx) * 2u, 2u, table.size())) {
                        return be16(table.data() + soff + 6u + static_cast<size_t>(covIdx) * 2u);
                    }
                }
            }
        }
        return gid;
    }

    void applyLookups(
        std::vector<uint16_t>& glyphs,
        const std::vector<uint16_t>& order,
        std::vector<uint32_t>* runCps = nullptr
    ) const {
        if (table.empty() || glyphs.empty() || order.empty()) return;
        for (uint16_t lIdx : order) {
            if (lIdx >= lookups.size()) continue;
            const auto& lk = lookups[lIdx];
            if (lk.type != 1u && lk.type != 4u) continue; // SingleSubst (1) & LigatureSubst (4)
            for (size_t i = 0; i < glyphs.size(); ) {
                bool replaced = false;
                for (size_t soff : lk.subtableOffsets) {
                    if (!inRange(soff, 6u, table.size())) continue;
                    const uint16_t fmt = be16(table.data() + soff);
                    const uint16_t covRel = be16(table.data() + soff + 2u);
                    const int32_t covIdx = findCoverageIndex(table, soff + covRel, glyphs[i]);
                    if (covIdx < 0) continue;

                    if (lk.type == 1u) {
                        if (fmt == 1u) {
                            const int16_t delta = beS16(table.data() + soff + 4u);
                            glyphs[i] = static_cast<uint16_t>(static_cast<int32_t>(glyphs[i]) + delta);
                            replaced = true;
                            break;
                        }
                        if (fmt == 2u) {
                            const uint16_t gCount = be16(table.data() + soff + 4u);
                            if (covIdx < static_cast<int32_t>(gCount) &&
                                inRange(soff + 6u + static_cast<size_t>(covIdx) * 2u, 2u, table.size())) {
                                glyphs[i] = be16(table.data() + soff + 6u + static_cast<size_t>(covIdx) * 2u);
                                replaced = true;
                                break;
                            }
                        }
                    } else if (lk.type == 4u && fmt == 1u) {
                        const uint16_t setCount = be16(table.data() + soff + 4u);
                        if (covIdx >= static_cast<int32_t>(setCount)) continue;
                        if (!inRange(soff + 6u + static_cast<size_t>(covIdx) * 2u, 2u, table.size())) continue;
                        const size_t setOff = soff + be16(table.data() + soff + 6u + static_cast<size_t>(covIdx) * 2u);
                        if (!inRange(setOff, 2u, table.size())) continue;
                        const uint16_t ligCount = be16(table.data() + setOff);
                        if (!inRange(setOff + 2u, static_cast<size_t>(ligCount) * 2u, table.size())) continue;
                        for (uint16_t li = 0; li < ligCount; ++li) {
                            const size_t ligOff = setOff + be16(table.data() + setOff + 2u + static_cast<size_t>(li) * 2u);
                            if (!inRange(ligOff, 4u, table.size())) continue;
                            const uint16_t ligGlyph = be16(table.data() + ligOff);
                            const uint16_t compCount = be16(table.data() + ligOff + 2u);
                            if (compCount < 2u || i + compCount > glyphs.size()) continue;
                            if (!inRange(ligOff + 4u, static_cast<size_t>(compCount - 1u) * 2u, table.size())) continue;
                            bool match = true;
                            for (uint16_t c = 1u; c < compCount; ++c) {
                                const uint16_t need = be16(table.data() + ligOff + 4u + static_cast<size_t>(c - 1u) * 2u);
                                if (glyphs[i + c] != need) { match = false; break; }
                            }
                            if (match) {
                                glyphs[i] = ligGlyph;
                                glyphs.erase(glyphs.begin() + static_cast<std::ptrdiff_t>(i + 1u),
                                             glyphs.begin() + static_cast<std::ptrdiff_t>(i + compCount));
                                if (runCps && i + compCount <= runCps->size()) {
                                    runCps->erase(runCps->begin() + static_cast<std::ptrdiff_t>(i + 1u),
                                                  runCps->begin() + static_cast<std::ptrdiff_t>(i + compCount));
                                }
                                replaced = true;
                                break;
                            }
                        }
                        if (replaced) break;
                    }
                }
                ++i;
            }
        }
    }
};

// ==================== Arabic / Urdu / Kashmiri / Sindhi Contextual Forms ====================

struct ArabicForm {
    uint32_t base;
    uint32_t isolated;
    uint32_t finalForm;
    uint32_t initialForm; // 0 if right-joining only
    uint32_t medialForm;  // 0 if right-joining only
};

constexpr std::array<ArabicForm, 53> kArabicForms = {{
    {0x0621, 0xFE80, 0x0000, 0x0000, 0x0000}, // hamza
    {0x0622, 0xFE81, 0xFE82, 0x0000, 0x0000}, // alef madda
    {0x0623, 0xFE83, 0xFE84, 0x0000, 0x0000}, // alef hamza above
    {0x0624, 0xFE85, 0xFE86, 0x0000, 0x0000}, // waw hamza
    {0x0625, 0xFE87, 0xFE88, 0x0000, 0x0000}, // alef hamza below
    {0x0626, 0xFE89, 0xFE8A, 0xFE8B, 0xFE8C}, // yeh hamza
    {0x0627, 0xFE8D, 0xFE8E, 0x0000, 0x0000}, // alef
    {0x0628, 0xFE8F, 0xFE90, 0xFE91, 0xFE92}, // beh
    {0x0629, 0xFE93, 0xFE94, 0x0000, 0x0000}, // teh marbuta
    {0x062A, 0xFE95, 0xFE96, 0xFE97, 0xFE98}, // teh
    {0x062B, 0xFE99, 0xFE9A, 0xFE9B, 0xFE9C}, // theh
    {0x062C, 0xFE9D, 0xFE9E, 0xFE9F, 0xFEA0}, // jeem
    {0x062D, 0xFEA1, 0xFEA2, 0xFEA3, 0xFEA4}, // hah
    {0x062E, 0xFEA5, 0xFEA6, 0xFEA7, 0xFEA8}, // khah
    {0x062F, 0xFEA9, 0xFEAA, 0x0000, 0x0000}, // dal
    {0x0630, 0xFEAB, 0xFEAC, 0x0000, 0x0000}, // thal
    {0x0631, 0xFEAD, 0xFEAE, 0x0000, 0x0000}, // reh
    {0x0632, 0xFEAF, 0xFEB0, 0x0000, 0x0000}, // zain
    {0x0633, 0xFEB1, 0xFEB2, 0xFEB3, 0xFEB4}, // seen
    {0x0634, 0xFEB5, 0xFEB6, 0xFEB7, 0xFEB8}, // sheen
    {0x0635, 0xFEB9, 0xFEBA, 0xFEBB, 0xFEBC}, // sad
    {0x0636, 0xFEBD, 0xFEBE, 0xFEBF, 0xFEC0}, // dad
    {0x0637, 0xFEC1, 0xFEC2, 0xFEC3, 0xFEC4}, // tah
    {0x0638, 0xFEC5, 0xFEC6, 0xFEC7, 0xFEC8}, // zah
    {0x0639, 0xFEC9, 0xFECA, 0xFECB, 0xFECC}, // ain
    {0x063A, 0xFECD, 0xFECE, 0xFECF, 0xFED0}, // ghain
    {0x0641, 0xFED1, 0xFED2, 0xFED3, 0xFED4}, // feh
    {0x0642, 0xFED5, 0xFED6, 0xFED7, 0xFED8}, // qaf
    {0x0643, 0xFED9, 0xFEDA, 0xFEDB, 0xFEDC}, // kaf
    {0x0644, 0xFEDD, 0xFEDE, 0xFEDF, 0xFEE0}, // lam
    {0x0645, 0xFEE1, 0xFEE2, 0xFEE3, 0xFEE4}, // meem
    {0x0646, 0xFEE5, 0xFEE6, 0xFEE7, 0xFEE8}, // noon
    {0x0647, 0xFEE9, 0xFEEA, 0xFEEB, 0xFEEC}, // heh
    {0x0648, 0xFEED, 0xFEEE, 0x0000, 0x0000}, // waw
    {0x0649, 0xFEEF, 0xFEF0, 0x0000, 0x0000}, // alef maksura
    {0x064A, 0xFEF1, 0xFEF2, 0xFEF3, 0xFEF4}, // yeh
    {0x0679, 0xFB66, 0xFB67, 0xFB68, 0xFB69}, // tteh (Urdu)
    {0x067A, 0xFB5E, 0xFB5F, 0xFB60, 0xFB61}, // tteheh (Sindhi)
    {0x067B, 0xFB52, 0xFB53, 0xFB54, 0xFB55}, // beeh (Sindhi)
    {0x067E, 0xFB56, 0xFB57, 0xFB58, 0xFB59}, // peh (Urdu)
    {0x0683, 0xFB76, 0xFB77, 0xFB78, 0xFB79}, // nyeh (Sindhi)
    {0x0686, 0xFB7A, 0xFB7B, 0xFB7C, 0xFB7D}, // tcheh (Urdu)
    {0x0688, 0xFB88, 0xFB89, 0x0000, 0x0000}, // ddal (Urdu)
    {0x068C, 0xFB84, 0xFB85, 0x0000, 0x0000}, // ddahal (Sindhi)
    {0x0691, 0xFB8C, 0xFB8D, 0x0000, 0x0000}, // rreh (Urdu)
    {0x0698, 0xFB8A, 0xFB8B, 0x0000, 0x0000}, // jeh (Urdu/Kashmiri)
    {0x06A9, 0xFB8E, 0xFB8F, 0xFB90, 0xFB91}, // keheh (Urdu/Kashmiri)
    {0x06AF, 0xFB92, 0xFB93, 0xFB94, 0xFB95}, // gaf (Urdu)
    {0x06BA, 0xFB9E, 0xFB9F, 0x0000, 0x0000}, // noon ghunna (Urdu)
    {0x06BE, 0xFBAA, 0xFBAB, 0xFBAC, 0xFBAD}, // heh doachashmee (Urdu/Kashmiri/Sindhi)
    {0x06C1, 0xFBA6, 0xFBA7, 0xFBA8, 0xFBA9}, // heh goal (Urdu/Kashmiri)
    {0x06CC, 0xFBFC, 0xFBFD, 0xFBFE, 0xFBFF}, // farsi yeh (Urdu)
    {0x06D2, 0xFBAE, 0xFBAF, 0x0000, 0x0000}, // yeh barree (Urdu, right-joining only)
}};

const ArabicForm* findArabicForm(uint32_t cp) noexcept {
    for (const auto& f : kArabicForms) {
        if (f.base == cp) return &f;
    }
    return nullptr;
}

// Sindhi letters with no Unicode Presentation Forms codepoints — shaped via font GSUB init/medi/fina lookups
bool isArabicGsubDualJoin(uint32_t cp) noexcept {
    return cp == 0x067Du || // teheh (ٽ)
           cp == 0x06AAu;   // swash kaf (ڪ)
}

bool isArabicGsubRightJoin(uint32_t cp) noexcept {
    return cp == 0x068Au;   // dal with dot below (ڊ)
}

bool isArabicDualJoin(uint32_t cp) noexcept {
    if (const auto* f = findArabicForm(cp)) return f->initialForm != 0;
    return isArabicGsubDualJoin(cp);
}

bool isArabicRightJoin(uint32_t cp) noexcept {
    if (const auto* f = findArabicForm(cp)) return f->finalForm != 0;
    return isArabicGsubDualJoin(cp) || isArabicGsubRightJoin(cp);
}

bool isIndicConsonant(uint32_t cp) noexcept {
    return (cp >= 0x0915u && cp <= 0x0939u) || (cp >= 0x0958u && cp <= 0x095Fu) ||
           (cp >= 0x0995u && cp <= 0x09B9u) || (cp >= 0x09DCu && cp <= 0x09DFu) ||
           (cp >= 0x0A15u && cp <= 0x0A39u) || (cp >= 0x0A59u && cp <= 0x0A5Eu) ||
           (cp >= 0x0A95u && cp <= 0x0AB9u) ||
           (cp >= 0x0B15u && cp <= 0x0B39u) ||
           (cp >= 0x0B95u && cp <= 0x0BB9u) ||
           (cp >= 0x0C15u && cp <= 0x0C39u) ||
           (cp >= 0x0C95u && cp <= 0x0CB9u) ||
           (cp >= 0x0D15u && cp <= 0x0D3Au);
}

bool isIndicVirama(uint32_t cp) noexcept {
    return cp == 0x094Du || cp == 0x09CDu || cp == 0x0A4Du || cp == 0x0ACDu ||
           cp == 0x0B4Du || cp == 0x0BCDu || cp == 0x0C4Du || cp == 0x0CCDu || cp == 0x0D4Du;
}

bool isIndicNukta(uint32_t cp) noexcept {
    return cp == 0x093Cu || cp == 0x09BCu || cp == 0x0A3Cu || cp == 0x0ABCu || cp == 0x0B3Cu;
}

bool isIndicScript(NokiaFontScript s) noexcept {
    return s >= NokiaFontScript::DEVANAGARI && s <= NokiaFontScript::MALAYALAM;
}

struct FontSlot {
    bool loaded = false;
    std::vector<uint8_t> bytes;
    stbtt_fontinfo info{};
    GsubData gsub;
    NokiaGposTable gpos;
};

struct GlyphCacheKey {
    uint8_t script = 0;
    int32_t glyphIndex = 0;
    int32_t pixelHeight = 0;

    bool operator==(const GlyphCacheKey& o) const noexcept {
        return script == o.script && glyphIndex == o.glyphIndex && pixelHeight == o.pixelHeight;
    }
};

struct GlyphCacheKeyHash {
    size_t operator()(const GlyphCacheKey& k) const noexcept {
        size_t h = static_cast<size_t>(k.script);
        h = h * 1315423911u + static_cast<size_t>(k.glyphIndex);
        h = h * 1315423911u + static_cast<size_t>(k.pixelHeight);
        return h;
    }
};

} // namespace

struct NokiaFontEngine::Impl {
    mutable std::mutex mutex;
    std::array<FontSlot, kScriptCount> slots{};
    mutable std::unordered_map<GlyphCacheKey, NokiaGlyphBitmap, GlyphCacheKeyHash> cache;
    size_t loadedCount = 0;

    const FontSlot* slotFor(NokiaFontScript script) const noexcept {
        const size_t idx = static_cast<size_t>(script);
        if (idx < kScriptCount && slots[idx].loaded) return &slots[idx];
        const size_t latinIdx = static_cast<size_t>(NokiaFontScript::LATIN);
        if (slots[latinIdx].loaded) return &slots[latinIdx];
        return nullptr;
    }

    std::pair<NokiaFontScript, int32_t> resolveGlyph(NokiaFontScript preferred, uint32_t cp) const noexcept {
        const size_t idx = static_cast<size_t>(preferred);
        if (idx < kScriptCount && slots[idx].loaded) {
            const int32_t gi = stbtt_FindGlyphIndex(&slots[idx].info, static_cast<int>(cp));
            if (gi != 0) return {preferred, gi};
        }
        const size_t latinIdx = static_cast<size_t>(NokiaFontScript::LATIN);
        if (preferred != NokiaFontScript::LATIN && slots[latinIdx].loaded) {
            const int32_t gi = stbtt_FindGlyphIndex(&slots[latinIdx].info, static_cast<int>(cp));
            if (gi != 0) return {NokiaFontScript::LATIN, gi};
        }
        return {preferred, 0};
    }

    const NokiaGlyphBitmap* rasterizeLocked(NokiaFontScript script, int32_t glyphIndex, int32_t pixelHeight) const {
        if (pixelHeight < 6) pixelHeight = 6;
        if (pixelHeight > 128) pixelHeight = 128;
        const GlyphCacheKey key{static_cast<uint8_t>(script), glyphIndex, pixelHeight};
        if (auto it = cache.find(key); it != cache.end()) return &it->second;

        const FontSlot* slot = slotFor(script);
        if (!slot || glyphIndex <= 0) return nullptr;

        if (cache.size() >= kMaxGlyphCacheEntries) {
            cache.clear();
        }

        const float scale = stbtt_ScaleForPixelHeight(&slot->info, static_cast<float>(pixelHeight));
        int adv = 0, lsb = 0;
        stbtt_GetGlyphHMetrics(&slot->info, glyphIndex, &adv, &lsb);

        NokiaGlyphBitmap bmp;
        bmp.advanceX = static_cast<int32_t>(std::lround(static_cast<float>(adv) * scale));

        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        stbtt_GetGlyphBitmapBox(&slot->info, glyphIndex, scale, scale, &x0, &y0, &x1, &y1);
        const int w = x1 - x0;
        const int h = y1 - y0;
        if (w > 0 && h > 0 && w <= 256 && h <= 256) {
            bmp.width = w;
            bmp.height = h;
            bmp.xoff = x0;
            bmp.yoff = y0;
            bmp.alpha.resize(static_cast<size_t>(w) * static_cast<size_t>(h));
            stbtt_MakeGlyphBitmap(&slot->info, bmp.alpha.data(), w, h, w, scale, scale, glyphIndex);
        }

        auto [it, _] = cache.emplace(key, std::move(bmp));
        return &it->second;
    }
};

NokiaFontEngine& NokiaFontEngine::instance() {
    static NokiaFontEngine eng;
    return eng;
}

NokiaFontEngine::NokiaFontEngine() : impl_(new Impl()) {}

NokiaFontEngine::~NokiaFontEngine() {
    delete impl_;
    impl_ = nullptr;
}

uint32_t NokiaFontEngine::decodeUtf8(std::string_view str, size_t& pos) noexcept {
    if (pos >= str.size()) return 0;
    const unsigned char b0 = static_cast<unsigned char>(str[pos]);
    if (b0 < 0x80u) {
        ++pos;
        return b0;
    }
    if ((b0 & 0xE0u) == 0xC0u && pos + 1u < str.size()) {
        const unsigned char b1 = static_cast<unsigned char>(str[pos + 1u]);
        if ((b1 & 0xC0u) == 0x80u) {
            pos += 2u;
            const uint32_t cp = ((static_cast<uint32_t>(b0 & 0x1Fu)) << 6u) | static_cast<uint32_t>(b1 & 0x3Fu);
            return (cp >= 0x80u) ? cp : 0xFFFDu;
        }
    } else if ((b0 & 0xF0u) == 0xE0u && pos + 2u < str.size()) {
        const unsigned char b1 = static_cast<unsigned char>(str[pos + 1u]);
        const unsigned char b2 = static_cast<unsigned char>(str[pos + 2u]);
        if ((b1 & 0xC0u) == 0x80u && (b2 & 0xC0u) == 0x80u) {
            pos += 3u;
            const uint32_t cp = ((static_cast<uint32_t>(b0 & 0x0Fu)) << 12u) |
                                ((static_cast<uint32_t>(b1 & 0x3Fu)) << 6u) |
                                static_cast<uint32_t>(b2 & 0x3Fu);
            return (cp >= 0x800u && !(cp >= 0xD800u && cp <= 0xDFFFu)) ? cp : 0xFFFDu;
        }
    } else if ((b0 & 0xF8u) == 0xF0u && pos + 3u < str.size()) {
        const unsigned char b1 = static_cast<unsigned char>(str[pos + 1u]);
        const unsigned char b2 = static_cast<unsigned char>(str[pos + 2u]);
        const unsigned char b3 = static_cast<unsigned char>(str[pos + 3u]);
        if ((b1 & 0xC0u) == 0x80u && (b2 & 0xC0u) == 0x80u && (b3 & 0xC0u) == 0x80u) {
            pos += 4u;
            const uint32_t cp = ((static_cast<uint32_t>(b0 & 0x07u)) << 18u) |
                                ((static_cast<uint32_t>(b1 & 0x3Fu)) << 12u) |
                                ((static_cast<uint32_t>(b2 & 0x3Fu)) << 6u) |
                                static_cast<uint32_t>(b3 & 0x3Fu);
            return (cp >= 0x10000u && cp <= 0x10FFFFu) ? cp : 0xFFFDu;
        }
    }
    ++pos;
    return 0xFFFDu;
}

size_t NokiaFontEngine::utf8Length(std::string_view str) noexcept {
    size_t pos = 0, count = 0;
    while (pos < str.size()) {
        decodeUtf8(str, pos);
        ++count;
    }
    return count;
}

bool NokiaFontEngine::isRtlCodepoint(uint32_t cp) noexcept {
    return (cp >= 0x0590u && cp <= 0x08FFu) ||
           (cp >= 0xFB1Du && cp <= 0xFDFFu) ||
           (cp >= 0xFE70u && cp <= 0xFEFCu);
}

bool NokiaFontEngine::isCombiningCodepoint(uint32_t cp) noexcept {
    return (cp >= 0x0300u && cp <= 0x036Fu) ||
           (cp >= 0x0610u && cp <= 0x061Au) ||
           (cp >= 0x064Bu && cp <= 0x065Fu) || cp == 0x0670u ||
           (cp >= 0x06D6u && cp <= 0x06DCu) || (cp >= 0x06DFu && cp <= 0x06E4u) ||
           (cp >= 0x06E7u && cp <= 0x06E8u) || (cp >= 0x06EAu && cp <= 0x06EDu) ||
           cp == 0x0900u || cp == 0x0901u || cp == 0x0902u || cp == 0x093Cu ||
           (cp >= 0x0941u && cp <= 0x0948u) || cp == 0x094Du ||
           (cp >= 0x0951u && cp <= 0x0954u) || (cp >= 0x0962u && cp <= 0x0963u) ||
           cp == 0x0981u || cp == 0x09BCu || (cp >= 0x09C1u && cp <= 0x09C4u) || cp == 0x09CDu ||
           (cp >= 0x09E2u && cp <= 0x09E3u) ||
           cp == 0x0A01u || cp == 0x0A02u || cp == 0x0A3Cu || (cp >= 0x0A41u && cp <= 0x0A4Du) ||
           (cp >= 0x0A70u && cp <= 0x0A71u) ||
           cp == 0x0A81u || cp == 0x0A82u || cp == 0x0ABCu || (cp >= 0x0AC1u && cp <= 0x0ACDu) ||
           cp == 0x0B01u || cp == 0x0B3Cu || (cp >= 0x0B41u && cp <= 0x0B4Du) ||
           cp == 0x0B82u || cp == 0x0BCDu ||
           (cp >= 0x0C46u && cp <= 0x0C4Du) || (cp >= 0x0C55u && cp <= 0x0C56u) ||
           (cp >= 0x0CCCu && cp <= 0x0CCDu) ||
           (cp >= 0x0D3Bu && cp <= 0x0D3Cu) || cp == 0x0D4Du ||
           cp == 0x200Cu || cp == 0x200Du || cp == 0xFE0Eu || cp == 0xFE0Fu;
}

bool NokiaFontEngine::isIndicPreBaseVowel(uint32_t cp) noexcept {
    return cp == 0x093Fu || // Devanagari I
           cp == 0x09BFu || cp == 0x09C7u || cp == 0x09C8u || // Bengali I, E, AI
           cp == 0x0A3Fu || // Gurmukhi I
           cp == 0x0ABFu || // Gujarati I
           cp == 0x0B47u || // Oriya E
           cp == 0x0BC6u || cp == 0x0BC7u || cp == 0x0BC8u || // Tamil E, EE, AI
           cp == 0x0D46u || cp == 0x0D47u || cp == 0x0D48u;   // Malayalam E, EE, AI
}

NokiaFontScript NokiaFontEngine::scriptForCodepoint(uint32_t cp) noexcept {
    if ((cp >= 0x0900u && cp <= 0x097Fu) || (cp >= 0xA8E0u && cp <= 0xA8FFu)) return NokiaFontScript::DEVANAGARI;
    if (cp >= 0x0980u && cp <= 0x09FFu) return NokiaFontScript::BENGALI;
    if (cp >= 0x0A00u && cp <= 0x0A7Fu) return NokiaFontScript::GURMUKHI;
    if (cp >= 0x0A80u && cp <= 0x0AFFu) return NokiaFontScript::GUJARATI;
    if (cp >= 0x0B00u && cp <= 0x0B7Fu) return NokiaFontScript::ORIYA;
    if (cp >= 0x0B80u && cp <= 0x0BFFu) return NokiaFontScript::TAMIL;
    if (cp >= 0x0C00u && cp <= 0x0C7Fu) return NokiaFontScript::TELUGU;
    if (cp >= 0x0C80u && cp <= 0x0CFFu) return NokiaFontScript::KANNADA;
    if (cp >= 0x0D00u && cp <= 0x0D7Fu) return NokiaFontScript::MALAYALAM;
    if (cp >= 0x1C50u && cp <= 0x1C7Fu) return NokiaFontScript::OL_CHIKI;
    if ((cp >= 0x0600u && cp <= 0x06FFu) || (cp >= 0x0750u && cp <= 0x077Fu) ||
        (cp >= 0x08A0u && cp <= 0x08FFu) || (cp >= 0xFB50u && cp <= 0xFDFFu) ||
        (cp >= 0xFE70u && cp <= 0xFEFFu)) {
        return NokiaFontScript::ARABIC;
    }
    return NokiaFontScript::LATIN;
}

const char* NokiaFontEngine::fontFileName(NokiaFontScript script) noexcept {
    switch (script) {
        case NokiaFontScript::LATIN: return "noto_sans.ttf";
        case NokiaFontScript::DEVANAGARI: return "noto_sans_devanagari.ttf";
        case NokiaFontScript::BENGALI: return "noto_sans_bengali.ttf";
        case NokiaFontScript::GURMUKHI: return "noto_sans_gurmukhi.ttf";
        case NokiaFontScript::GUJARATI: return "noto_sans_gujarati.ttf";
        case NokiaFontScript::ORIYA: return "noto_sans_oriya.ttf";
        case NokiaFontScript::TAMIL: return "noto_sans_tamil.ttf";
        case NokiaFontScript::TELUGU: return "noto_sans_telugu.ttf";
        case NokiaFontScript::KANNADA: return "noto_sans_kannada.ttf";
        case NokiaFontScript::MALAYALAM: return "noto_sans_malayalam.ttf";
        case NokiaFontScript::OL_CHIKI: return "noto_sans_ol_chiki.ttf";
        case NokiaFontScript::ARABIC: return "noto_sans_arabic.ttf";
        default: return "";
    }
}

bool NokiaFontEngine::loadFontFromMemory(NokiaFontScript script, const uint8_t* data, size_t size) {
    if (!data || size < 64u || size > kMaxFontBytes) return false;
    const size_t idx = static_cast<size_t>(script);
    if (idx >= kScriptCount) return false;

    std::lock_guard<std::mutex> lock(impl_->mutex);
    FontSlot candidate;
    candidate.bytes.assign(data, data + size);
    const int offset = stbtt_GetFontOffsetForIndex(candidate.bytes.data(), 0);
    if (offset < 0 || !stbtt_InitFont(&candidate.info, candidate.bytes.data(), offset)) {
        return false;
    }
    candidate.gsub.parseFromFont(candidate.bytes.data(), candidate.bytes.size());
    candidate.gpos.parseFromFont(candidate.bytes.data(), candidate.bytes.size());
    candidate.loaded = true;

    const bool wasLoaded = impl_->slots[idx].loaded;
    impl_->slots[idx] = std::move(candidate);
    if (!wasLoaded) ++impl_->loadedCount;
    impl_->cache.clear();
    return true;
}

bool NokiaFontEngine::loadFontFromFile(NokiaFontScript script, const std::string& path) {
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs.is_open()) return false;
    const std::streamsize sz = ifs.tellg();
    if (sz <= 0 || static_cast<size_t>(sz) > kMaxFontBytes) return false;
    ifs.seekg(0, std::ios::beg);
    std::vector<uint8_t> buf(static_cast<size_t>(sz));
    if (!ifs.read(reinterpret_cast<char*>(buf.data()), sz)) return false;
    return loadFontFromMemory(script, buf.data(), buf.size());
}

size_t NokiaFontEngine::loadFontsFromDirectory(const std::string& dirPath) {
    size_t loaded = 0;
    for (size_t i = 0; i < kScriptCount; ++i) {
        const auto script = static_cast<NokiaFontScript>(i);
        const char* fn = fontFileName(script);
        if (!fn || fn[0] == '\0') continue;
        std::string full = dirPath;
        if (!full.empty() && full.back() != '/') full.push_back('/');
        full += fn;
        if (loadFontFromFile(script, full)) ++loaded;
    }
    return loaded;
}

bool NokiaFontEngine::hasAnyFontLoaded() const noexcept {
    std::lock_guard<std::mutex> lock(impl_->mutex);
    return impl_->loadedCount > 0;
}

bool NokiaFontEngine::hasFont(NokiaFontScript script) const noexcept {
    const size_t idx = static_cast<size_t>(script);
    if (idx >= kScriptCount) return false;
    std::lock_guard<std::mutex> lock(impl_->mutex);
    return impl_->slots[idx].loaded;
}

size_t NokiaFontEngine::loadedFontCount() const noexcept {
    std::lock_guard<std::mutex> lock(impl_->mutex);
    return impl_->loadedCount;
}

void NokiaFontEngine::clear() {
    std::lock_guard<std::mutex> lock(impl_->mutex);
    for (auto& s : impl_->slots) {
        s.loaded = false;
        s.bytes.clear();
        s.gsub.clear();
        s.gpos.clear();
    }
    impl_->cache.clear();
    impl_->loadedCount = 0;
}

std::vector<uint32_t> NokiaFontEngine::reorderIndicPreBase(const std::vector<uint32_t>& cps) {
    std::vector<uint32_t> out = cps;
    for (size_t i = 1; i < out.size(); ++i) {
        if (!isIndicPreBaseVowel(out[i])) continue;
        size_t insertPos = i;
        while (insertPos > 0) {
            size_t prev = insertPos - 1u;
            if (isIndicNukta(out[prev]) && prev > 0) --prev;
            if (isIndicConsonant(out[prev])) {
                insertPos = prev;
                if (insertPos >= 1u && isIndicVirama(out[insertPos - 1u])) {
                    --insertPos;
                    continue;
                }
                break;
            }
            break;
        }
        if (insertPos < i) {
            const uint32_t vowel = out[i];
            out.erase(out.begin() + static_cast<std::ptrdiff_t>(i));
            out.insert(out.begin() + static_cast<std::ptrdiff_t>(insertPos), vowel);
        }
    }
    return out;
}

std::vector<uint32_t> NokiaFontEngine::applyArabicJoining(const std::vector<uint32_t>& cps) {
    std::vector<uint32_t> out;
    out.reserve(cps.size());
    auto isTransparent = [](uint32_t c) noexcept {
        return (c >= 0x064Bu && c <= 0x065Fu) || c == 0x0670u;
    };
    auto findPrevBase = [&](size_t idx) -> uint32_t {
        size_t j = idx;
        while (j > 0) {
            --j;
            if (!isTransparent(cps[j])) return cps[j];
        }
        return 0;
    };
    auto findNextBase = [&](size_t idx) -> uint32_t {
        size_t j = idx + 1u;
        while (j < cps.size()) {
            if (!isTransparent(cps[j])) return cps[j];
            ++j;
        }
        return 0;
    };

    for (size_t i = 0; i < cps.size(); ++i) {
        const uint32_t c = cps[i];
        const ArabicForm* form = findArabicForm(c);
        if (!form) {
            out.push_back(c);
            continue;
        }
        const uint32_t prev = findPrevBase(i);
        const uint32_t next = findNextBase(i);
        const bool joinPrev = isArabicDualJoin(prev);
        const bool joinNext = (form->initialForm != 0) && isArabicRightJoin(next);

        uint32_t shaped = form->isolated;
        if (joinPrev && joinNext && form->medialForm != 0) {
            shaped = form->medialForm;
        } else if (joinPrev && form->finalForm != 0) {
            shaped = form->finalForm;
        } else if (joinNext && form->initialForm != 0) {
            shaped = form->initialForm;
        }
        out.push_back(shaped);
    }
    return out;
}

std::vector<NokiaShapedGlyph> NokiaFontEngine::shapeText(
    std::string_view utf8,
    int32_t pixelHeight,
    bool preferRtl
) const {
    std::vector<NokiaShapedGlyph> result;
    if (utf8.empty()) return result;

    std::vector<uint32_t> cps;
    cps.reserve(utf8.size());
    bool hasRtl = false;
    bool hasIndic = false;
    size_t pos = 0;
    while (pos < utf8.size()) {
        const uint32_t cp = decodeUtf8(utf8, pos);
        if (cp == 0x200Cu || cp == 0x200Du) continue; // handled implicitly
        if (isRtlCodepoint(cp)) hasRtl = true;
        if (isIndicScript(scriptForCodepoint(cp))) hasIndic = true;
        cps.push_back(cp);
    }
    if (cps.empty()) return result;

    if (hasIndic) {
        cps = reorderIndicPreBase(cps);
    }
    // Track GSUB contextual form (0=none/isol, 1=fina, 2=init, 3=medi) for base Arabic letters
    // without Unicode Presentation Forms (e.g., Sindhi ٽ 0x067D, ڊ 0x068A, ڪ 0x06AA).
    std::vector<uint8_t> arabicCtxForms(cps.size(), 0u);
    if (hasRtl) {
        auto isTransparent = [](uint32_t c) noexcept {
            return (c >= 0x064Bu && c <= 0x065Fu) || c == 0x0670u;
        };
        auto findPrevBase = [&](size_t idx) -> uint32_t {
            size_t j = idx;
            while (j > 0) {
                --j;
                if (!isTransparent(cps[j])) return cps[j];
            }
            return 0;
        };
        auto findNextBase = [&](size_t idx) -> uint32_t {
            size_t j = idx + 1u;
            while (j < cps.size()) {
                if (!isTransparent(cps[j])) return cps[j];
                ++j;
            }
            return 0;
        };
        for (size_t i = 0; i < cps.size(); ++i) {
            const uint32_t c = cps[i];
            if (!isArabicGsubDualJoin(c) && !isArabicGsubRightJoin(c)) continue;
            const bool joinPrev = isArabicDualJoin(findPrevBase(i));
            const bool joinNext = isArabicGsubDualJoin(c) && isArabicRightJoin(findNextBase(i));
            if (joinPrev && joinNext) arabicCtxForms[i] = 3u;
            else if (joinPrev) arabicCtxForms[i] = 1u;
            else if (joinNext) arabicCtxForms[i] = 2u;
        }
        cps = applyArabicJoining(cps);

        auto mirrorBracket = [](uint32_t c) noexcept -> uint32_t {
            switch (c) {
                case '(': return ')';
                case ')': return '(';
                case '[': return ']';
                case ']': return '[';
                case '{': return '}';
                case '}': return '{';
                case '<': return '>';
                case '>': return '<';
                case 0x00ABu: return 0x00BBu; // « -> »
                case 0x00BBu: return 0x00ABu; // » -> «
                default: return c;
            }
        };

        auto isStrongLtr = [](uint32_t c) noexcept -> bool {
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) return true;
            if ((c >= 0x00C0u && c <= 0x024Fu) || (c >= 0x0370u && c <= 0x052Fu)) return true;
            const NokiaFontScript s = scriptForCodepoint(c);
            return isIndicScript(s) || s == NokiaFontScript::OL_CHIKI;
        };

        auto isLtrRunChar = [](uint32_t c) noexcept -> bool {
            return (c >= '0' && c <= '9') ||
                   (c >= 'A' && c <= 'Z') ||
                   (c >= 'a' && c <= 'z') ||
                   (c >= 0x00C0u && c <= 0x024Fu) ||
                   isIndicScript(scriptForCodepoint(c)) ||
                   scriptForCodepoint(c) == NokiaFontScript::OL_CHIKI;
        };

        auto reverseRtlSegment = [&](size_t segStart, size_t segEnd) {
            if (segEnd <= segStart + 1u) return;
            std::reverse(cps.begin() + static_cast<std::ptrdiff_t>(segStart),
                         cps.begin() + static_cast<std::ptrdiff_t>(segEnd));
            std::reverse(arabicCtxForms.begin() + static_cast<std::ptrdiff_t>(segStart),
                         arabicCtxForms.begin() + static_cast<std::ptrdiff_t>(segEnd));
            // Keep combining marks immediately after their base glyph inside the reversed span
            size_t m = segStart;
            while (m < segEnd) {
                if (isCombiningCodepoint(cps[m])) {
                    size_t endM = m;
                    while (endM < segEnd && isCombiningCodepoint(cps[endM])) ++endM;
                    if (endM < segEnd) {
                        const uint32_t base = cps[endM];
                        const uint8_t baseCtx = arabicCtxForms[endM];
                        for (size_t k = endM; k > m; --k) {
                            cps[k] = cps[k - 1u];
                            arabicCtxForms[k] = arabicCtxForms[k - 1u];
                        }
                        cps[m] = base;
                        arabicCtxForms[m] = baseCtx;
                        std::reverse(cps.begin() + static_cast<std::ptrdiff_t>(m + 1u),
                                     cps.begin() + static_cast<std::ptrdiff_t>(endM + 1u));
                        std::reverse(arabicCtxForms.begin() + static_cast<std::ptrdiff_t>(m + 1u),
                                     arabicCtxForms.begin() + static_cast<std::ptrdiff_t>(endM + 1u));
                        m = endM + 1u;
                        continue;
                    }
                }
                ++m;
            }
            for (size_t k = segStart; k < segEnd; ++k) {
                cps[k] = mirrorBracket(cps[k]);
            }
            // Re-reverse embedded LTR/number runs inside this RTL span
            size_t r = segStart;
            while (r < segEnd) {
                if (isLtrRunChar(cps[r])) {
                    size_t rEnd = r;
                    while (rEnd < segEnd) {
                        const uint32_t ch = cps[rEnd];
                        if (isLtrRunChar(ch)) {
                            ++rEnd;
                        } else if ((ch == ':' || ch == '.' || ch == '-' || ch == '/' || ch == '+') &&
                                   rEnd + 1u < segEnd && isLtrRunChar(cps[rEnd + 1u])) {
                            ++rEnd;
                        } else {
                            break;
                        }
                    }
                    std::reverse(cps.begin() + static_cast<std::ptrdiff_t>(r),
                                 cps.begin() + static_cast<std::ptrdiff_t>(rEnd));
                    std::reverse(arabicCtxForms.begin() + static_cast<std::ptrdiff_t>(r),
                                 arabicCtxForms.begin() + static_cast<std::ptrdiff_t>(rEnd));
                    r = rEnd;
                } else {
                    ++r;
                }
            }
        };

        // Determine UAX #9 base paragraph direction from explicit preferRtl or first strong char
        bool paragraphIsRtl = preferRtl;
        if (!preferRtl) {
            for (uint32_t c : cps) {
                if (isRtlCodepoint(c)) { paragraphIsRtl = true; break; }
                if (isStrongLtr(c)) { paragraphIsRtl = false; break; }
            }
        }

        if (paragraphIsRtl) {
            reverseRtlSegment(0u, cps.size());
        } else {
            // LTR paragraph containing embedded RTL run(s): reverse only each RTL run
            size_t p = 0u;
            while (p < cps.size()) {
                if (!isRtlCodepoint(cps[p])) {
                    ++p;
                    continue;
                }
                const size_t runStart = p;
                size_t lastRtlEnd = p + 1u;
                size_t q = p + 1u;
                while (q < cps.size()) {
                    const uint32_t c = cps[q];
                    if (isRtlCodepoint(c)) {
                        lastRtlEnd = q + 1u;
                        ++q;
                    } else if (isCombiningCodepoint(c) && lastRtlEnd == q) {
                        lastRtlEnd = q + 1u;
                        ++q;
                    } else if (isStrongLtr(c)) {
                        break;
                    } else {
                        ++q;
                    }
                }
                reverseRtlSegment(runStart, lastRtlEnd);
                p = lastRtlEnd;
            }
        }
    }

    std::lock_guard<std::mutex> lock(impl_->mutex);
    result.reserve(cps.size());

    // Group contiguous script runs so OpenType GSUB ligatures/substitutions apply per-run
    size_t i = 0;
    while (i < cps.size()) {
        const NokiaFontScript runScript = scriptForCodepoint(cps[i]);
        size_t j = i + 1u;
        while (j < cps.size() && scriptForCodepoint(cps[j]) == runScript) {
            ++j;
        }

        const size_t sIdx = static_cast<size_t>(runScript);
        if (sIdx < kScriptCount && impl_->slots[sIdx].loaded) {
            const auto& slot = impl_->slots[sIdx];
            std::vector<uint16_t> gids;
            gids.reserve(j - i);
            std::vector<uint32_t> runCps;
            runCps.reserve(j - i);
            auto flushRun = [&](std::vector<uint16_t>& bufGids, std::vector<uint32_t>& bufCps) {
                if (bufGids.empty()) return;
                if (isIndicScript(runScript)) {
                    slot.gsub.applyLookups(bufGids, slot.gsub.indicOrderedLookups, &bufCps);
                }
                const float pxScale = stbtt_ScaleForPixelHeight(&slot.info, static_cast<float>(std::clamp(pixelHeight, 6, 128)));
                std::vector<GposOffset> gposOffsets;
                if (!slot.gpos.empty()) {
                    std::vector<float> advUnits(bufGids.size(), 0.0f);
                    std::vector<uint8_t> markFlags(bufGids.size(), 0u);
                    for (size_t g = 0; g < bufGids.size(); ++g) {
                        int adv = 0, lsb = 0;
                        stbtt_GetGlyphHMetrics(&slot.info, static_cast<int>(bufGids[g]), &adv, &lsb);
                        advUnits[g] = static_cast<float>(adv);
                        const uint32_t cpVal = g < bufCps.size() ? bufCps[g] : 0u;
                        markFlags[g] = isCombiningCodepoint(cpVal) ? 1u : 0u;
                    }
                    slot.gpos.apply(bufGids, advUnits, markFlags, runScript == NokiaFontScript::ARABIC, gposOffsets);
                }
                for (size_t g = 0; g < bufGids.size(); ++g) {
                    const auto* bmp = impl_->rasterizeLocked(runScript, bufGids[g], pixelHeight);
                    NokiaShapedGlyph sg;
                    sg.script = runScript;
                    sg.glyphIndex = bufGids[g];
                    sg.codepoint = g < bufCps.size() ? bufCps[g] : 0;
                    sg.advanceX = bmp ? bmp->advanceX : (pixelHeight / 2);
                    sg.isCombining = isCombiningCodepoint(sg.codepoint);
                    if (g < gposOffsets.size()) {
                        sg.offsetX = static_cast<int32_t>(std::lround(gposOffsets[g].xPlacement * pxScale));
                        sg.offsetY = -static_cast<int32_t>(std::lround(gposOffsets[g].yPlacement * pxScale));
                        const int32_t dAdv = static_cast<int32_t>(std::lround(gposOffsets[g].xAdvance * pxScale));
                        sg.advanceX = std::max<int32_t>(0, sg.advanceX + dAdv);
                    }
                    result.push_back(sg);
                }
                bufGids.clear();
                bufCps.clear();
            };
            for (size_t k = i; k < j; ++k) {
                auto [resolvedScript, gi] = impl_->resolveGlyph(runScript, cps[k]);
                if (resolvedScript == runScript && gi > 0) {
                    uint16_t gid = static_cast<uint16_t>(gi);
                    if (runScript == NokiaFontScript::ARABIC && k < arabicCtxForms.size()) {
                        const uint8_t cf = arabicCtxForms[k];
                        if (cf == 1u) gid = slot.gsub.applySingleLookupForGlyph(gid, slot.gsub.arabicFinaLookups);
                        else if (cf == 2u) gid = slot.gsub.applySingleLookupForGlyph(gid, slot.gsub.arabicInitLookups);
                        else if (cf == 3u) gid = slot.gsub.applySingleLookupForGlyph(gid, slot.gsub.arabicMediLookups);
                    }
                    gids.push_back(gid);
                    runCps.push_back(cps[k]);
                } else {
                    flushRun(gids, runCps);
                    const uint32_t cpVal = cps[k];
                    const bool isZeroWidth = (cpVal == 0xFE0Eu || cpVal == 0xFE0Fu || cpVal == 0x200Cu || cpVal == 0x200Du);
                    const bool isEmojiBox = (cpVal >= 0x1F000u && cpVal <= 0x1FAFFu) ||
                                            (cpVal >= 0x2600u && cpVal <= 0x27BFu) ||
                                            cpVal == 0x2B50u;
                    NokiaShapedGlyph fb;
                    fb.script = resolvedScript;
                    fb.glyphIndex = gi;
                    fb.codepoint = cpVal;
                    const auto* bmp = (gi > 0) ? impl_->rasterizeLocked(resolvedScript, gi, pixelHeight) : nullptr;
                    fb.advanceX = isZeroWidth ? 0 : (bmp ? bmp->advanceX : (isEmojiBox ? pixelHeight : (pixelHeight / 2)));
                    fb.isCombining = isZeroWidth || isCombiningCodepoint(cpVal);
                    fb.isFallbackAscii = !isZeroWidth && (gi <= 0);
                    result.push_back(fb);
                }
            }
            flushRun(gids, runCps);
        } else {
            for (size_t k = i; k < j; ++k) {
                const uint32_t cpVal = cps[k];
                auto [resolvedScript, gi] = impl_->resolveGlyph(runScript, cpVal);
                const bool isZeroWidth = (cpVal == 0xFE0Eu || cpVal == 0xFE0Fu || cpVal == 0x200Cu || cpVal == 0x200Du);
                const bool isEmojiBox = (cpVal >= 0x1F000u && cpVal <= 0x1FAFFu) ||
                                        (cpVal >= 0x2600u && cpVal <= 0x27BFu) ||
                                        cpVal == 0x2B50u;
                const auto* bmp = (gi > 0) ? impl_->rasterizeLocked(resolvedScript, gi, pixelHeight) : nullptr;
                NokiaShapedGlyph sg;
                sg.script = resolvedScript;
                sg.glyphIndex = gi;
                sg.codepoint = cpVal;
                sg.advanceX = isZeroWidth ? 0 : (bmp ? bmp->advanceX : (isEmojiBox ? pixelHeight : (pixelHeight / 2)));
                sg.isCombining = isZeroWidth || isCombiningCodepoint(cpVal);
                sg.isFallbackAscii = !isZeroWidth && (gi <= 0);
                result.push_back(sg);
            }
        }
        i = j;
    }

    return result;
}

int32_t NokiaFontEngine::measureTextWidth(
    std::string_view utf8,
    int32_t pixelHeight,
    bool preferRtl
) const {
    const auto glyphs = shapeText(utf8, pixelHeight, preferRtl);
    int32_t w = 0;
    for (const auto& g : glyphs) {
        w += g.advanceX;
    }
    return w;
}

std::string NokiaFontEngine::clipUtf8ToWidth(
    std::string_view utf8,
    int32_t maxWidthPx,
    int32_t pixelHeight,
    bool preferRtl
) const {
    if (maxWidthPx <= 0 || utf8.empty()) return "";
    if (measureTextWidth(utf8, pixelHeight, preferRtl) <= maxWidthPx) {
        return std::string(utf8);
    }
    const int32_t dotsW = measureTextWidth(".", pixelHeight, false);
    const int32_t budget = std::max(0, maxWidthPx - dotsW);
    std::string best;
    size_t pos = 0;
    while (pos < utf8.size()) {
        const size_t prev = pos;
        decodeUtf8(utf8, pos);
        const std::string_view candidate = utf8.substr(0, pos);
        if (measureTextWidth(candidate, pixelHeight, preferRtl) > budget) {
            if (prev == 0) return std::string(utf8.substr(0, pos));
            break;
        }
        best.assign(candidate);
    }
    if (best.empty()) return "";
    return best + ".";
}

const NokiaGlyphBitmap* NokiaFontEngine::getGlyphBitmap(
    NokiaFontScript script,
    int32_t glyphIndex,
    int32_t pixelHeight
) const {
    std::lock_guard<std::mutex> lock(impl_->mutex);
    return impl_->rasterizeLocked(script, glyphIndex, pixelHeight);
}

int32_t NokiaFontEngine::getLineAscent(NokiaFontScript script, int32_t pixelHeight) const {
    std::lock_guard<std::mutex> lock(impl_->mutex);
    const FontSlot* slot = impl_->slotFor(script);
    if (!slot) return static_cast<int32_t>(pixelHeight * 0.8f);
    int ascent = 0, descent = 0, lineGap = 0;
    stbtt_GetFontVMetrics(&slot->info, &ascent, &descent, &lineGap);
    const float scale = stbtt_ScaleForPixelHeight(&slot->info, static_cast<float>(pixelHeight));
    return static_cast<int32_t>(std::lround(static_cast<float>(ascent) * scale));
}

} // namespace nokia
