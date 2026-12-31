#ifndef NOKIA_GPOS_HPP
#define NOKIA_GPOS_HPP

#include <cstddef>
#include <cstdint>
#include <vector>

namespace nokia {

struct GposOffset {
    float xPlacement = 0.0f;
    float yPlacement = 0.0f;
    float xAdvance = 0.0f;
    int32_t attachTarget = -1; // index inside the run for mark attachment chains
};

struct GposLookup {
    uint16_t type = 0;
    uint16_t flag = 0;
    std::vector<size_t> subtableOffsets;
};

/**
 * Pure C++20, bounds-checked OpenType GPOS positioning engine.
 * Supports SinglePos (Type 1), PairPos kerning (Type 2),
 * Mark-to-Base (Type 4), Mark-to-Mark (Type 6), and ExtensionPos (Type 9).
 */
class NokiaGposTable {
public:
    void clear();
    bool parseFromFont(const uint8_t* fontBytes, size_t fontSize);
    [[nodiscard]] bool empty() const noexcept { return table_.empty(); }
    [[nodiscard]] size_t lookupCount() const noexcept { return lookups_.size(); }

    /* Applies GPOS positioning lookups in canonical OpenType order.
     * advUnits[i] holds the horizontal advance of glyph[i] in font design units.
     * isMark[i] identifies combining marks for IGNORE_MARKS and mark chains.
     * Returns per-glyph offsets in font design units (X right, Y up). */
    void apply(
        const std::vector<uint16_t>& glyphs,
        const std::vector<float>& advUnits,
        const std::vector<uint8_t>& isMark,
        bool isRtlScript,
        std::vector<GposOffset>& outOffsets
    ) const;

private:
    std::vector<uint8_t> table_;
    std::vector<GposLookup> lookups_;
    std::vector<uint16_t> orderedLookups_;
    std::vector<uint16_t> rtlLookups_;
};

} // namespace nokia

#endif // NOKIA_GPOS_HPP
