#include "NokiaGpos.hpp"

#include <algorithm>
#include <unordered_set>

namespace nokia {

namespace {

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

bool tagEquals(const uint8_t* t, const char* ref) noexcept {
    return t[0] == static_cast<uint8_t>(ref[0]) &&
           t[1] == static_cast<uint8_t>(ref[1]) &&
           t[2] == static_cast<uint8_t>(ref[2]) &&
           t[3] == static_cast<uint8_t>(ref[3]);
}

size_t valueRecordSize(uint16_t fmt) noexcept {
    size_t count = 0;
    for (uint16_t bit = 0x0001u; bit <= 0x0080u; bit <<= 1u) {
        if ((fmt & bit) != 0u) ++count;
    }
    return count * 2u;
}

struct ValueDelta {
    int16_t xPlacement = 0;
    int16_t yPlacement = 0;
    int16_t xAdvance = 0;
};

bool readValueRecord(const std::vector<uint8_t>& buf, size_t off, uint16_t fmt, ValueDelta& out) noexcept {
    const size_t sz = valueRecordSize(fmt);
    if (!inRange(off, sz, buf.size())) return false;
    size_t cur = off;
    if (fmt & 0x0001u) { out.xPlacement = beS16(buf.data() + cur); cur += 2u; }
    if (fmt & 0x0002u) { out.yPlacement = beS16(buf.data() + cur); cur += 2u; }
    if (fmt & 0x0004u) { out.xAdvance = beS16(buf.data() + cur); }
    return true;
}

int32_t findCoverageIndex(const std::vector<uint8_t>& buf, size_t covOff, uint16_t glyph) noexcept {
    if (!inRange(covOff, 4u, buf.size())) return -1;
    const uint16_t fmt = be16(buf.data() + covOff);
    if (fmt == 1u) {
        const uint16_t count = be16(buf.data() + covOff + 2u);
        if (!inRange(covOff + 4u, static_cast<size_t>(count) * 2u, buf.size())) return -1;
        int32_t lo = 0;
        int32_t hi = static_cast<int32_t>(count) - 1;
        while (lo <= hi) {
            const int32_t mid = lo + (hi - lo) / 2;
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
        int32_t lo = 0;
        int32_t hi = static_cast<int32_t>(rangeCount) - 1;
        while (lo <= hi) {
            const int32_t mid = lo + (hi - lo) / 2;
            const uint8_t* r = buf.data() + covOff + 4u + static_cast<size_t>(mid) * 6u;
            const uint16_t startG = be16(r);
            const uint16_t endG = be16(r + 2u);
            if (glyph < startG) hi = mid - 1;
            else if (glyph > endG) lo = mid + 1;
            else return static_cast<int32_t>(be16(r + 4u) + (glyph - startG));
        }
    }
    return -1;
}

uint16_t lookupClass(const std::vector<uint8_t>& buf, size_t clsOff, uint16_t glyph) noexcept {
    if (!inRange(clsOff, 4u, buf.size())) return 0u;
    const uint16_t fmt = be16(buf.data() + clsOff);
    if (fmt == 1u) {
        if (!inRange(clsOff, 6u, buf.size())) return 0u;
        const uint16_t startG = be16(buf.data() + clsOff + 2u);
        const uint16_t count = be16(buf.data() + clsOff + 4u);
        if (glyph < startG || glyph >= startG + count) return 0u;
        const size_t idx = static_cast<size_t>(glyph - startG);
        if (!inRange(clsOff + 6u + idx * 2u, 2u, buf.size())) return 0u;
        return be16(buf.data() + clsOff + 6u + idx * 2u);
    }
    if (fmt == 2u) {
        const uint16_t rangeCount = be16(buf.data() + clsOff + 2u);
        if (!inRange(clsOff + 4u, static_cast<size_t>(rangeCount) * 6u, buf.size())) return 0u;
        int32_t lo = 0;
        int32_t hi = static_cast<int32_t>(rangeCount) - 1;
        while (lo <= hi) {
            const int32_t mid = lo + (hi - lo) / 2;
            const uint8_t* r = buf.data() + clsOff + 4u + static_cast<size_t>(mid) * 6u;
            const uint16_t startG = be16(r);
            const uint16_t endG = be16(r + 2u);
            if (glyph < startG) hi = mid - 1;
            else if (glyph > endG) lo = mid + 1;
            else return be16(r + 4u);
        }
    }
    return 0u;
}

bool readAnchor(const std::vector<uint8_t>& buf, size_t anchorOff, float& outX, float& outY) noexcept {
    if (!inRange(anchorOff, 6u, buf.size())) return false;
    const uint16_t fmt = be16(buf.data() + anchorOff);
    if (fmt < 1u || fmt > 3u) return false;
    outX = static_cast<float>(beS16(buf.data() + anchorOff + 2u));
    outY = static_cast<float>(beS16(buf.data() + anchorOff + 4u));
    return true;
}

void computeAbsolutePenOffset(
    size_t idx,
    const std::vector<float>& penUnitsX,
    const std::vector<GposOffset>& offsets,
    float& absX,
    float& absY
) noexcept {
    absX = penUnitsX[idx] + offsets[idx].xPlacement;
    absY = offsets[idx].yPlacement;
}

void applySinglePos(
    const std::vector<uint8_t>& table,
    size_t soff,
    const std::vector<uint16_t>& glyphs,
    const std::vector<uint8_t>& isMark,
    bool ignoreMarks,
    std::vector<GposOffset>& out
) noexcept {
    if (!inRange(soff, 6u, table.size())) return;
    const uint16_t fmt = be16(table.data() + soff);
    const size_t covOff = soff + be16(table.data() + soff + 2u);
    const uint16_t valFmt = be16(table.data() + soff + 4u);
    if (valFmt == 0u) return;

    for (size_t i = 0; i < glyphs.size(); ++i) {
        if (ignoreMarks && isMark[i]) continue;
        const int32_t covIdx = findCoverageIndex(table, covOff, glyphs[i]);
        if (covIdx < 0) continue;
        ValueDelta d;
        if (fmt == 1u) {
            if (!readValueRecord(table, soff + 6u, valFmt, d)) continue;
        } else if (fmt == 2u) {
            if (!inRange(soff, 8u, table.size())) continue;
            const uint16_t valCount = be16(table.data() + soff + 6u);
            if (covIdx >= static_cast<int32_t>(valCount)) continue;
            const size_t recSz = valueRecordSize(valFmt);
            if (!readValueRecord(table, soff + 8u + static_cast<size_t>(covIdx) * recSz, valFmt, d)) continue;
        } else {
            return;
        }
        out[i].xPlacement += static_cast<float>(d.xPlacement);
        out[i].yPlacement += static_cast<float>(d.yPlacement);
        out[i].xAdvance += static_cast<float>(d.xAdvance);
    }
}

void applyPairPos(
    const std::vector<uint8_t>& table,
    size_t soff,
    const std::vector<uint16_t>& glyphs,
    const std::vector<uint8_t>& isMark,
    bool ignoreMarks,
    bool isRtlScript,
    std::vector<GposOffset>& out
) noexcept {
    if (!inRange(soff, 10u, table.size())) return;
    const uint16_t fmt = be16(table.data() + soff);
    const size_t covOff = soff + be16(table.data() + soff + 2u);
    const uint16_t vf1 = be16(table.data() + soff + 4u);
    const uint16_t vf2 = be16(table.data() + soff + 6u);
    const size_t sz1 = valueRecordSize(vf1);
    const size_t sz2 = valueRecordSize(vf2);
    const size_t pairRecSz = sz1 + sz2;
    if (pairRecSz == 0u) return;

    for (size_t i = 0; i + 1u < glyphs.size(); ++i) {
        if (ignoreMarks && isMark[i]) continue;
        size_t j = i + 1u;
        if (ignoreMarks) {
            while (j < glyphs.size() && isMark[j]) ++j;
            if (j >= glyphs.size()) break;
        }
        // In visually reversed RTL runs, logical (first, second) is (glyphs[j], glyphs[i]).
        const size_t firstIdx = isRtlScript ? j : i;
        const size_t secondIdx = isRtlScript ? i : j;
        const int32_t covIdx = findCoverageIndex(table, covOff, glyphs[firstIdx]);
        if (covIdx < 0) continue;

        ValueDelta d1, d2;
        bool matched = false;
        if (fmt == 1u) {
            const uint16_t setCount = be16(table.data() + soff + 8u);
            if (covIdx >= static_cast<int32_t>(setCount)) continue;
            const size_t setOffPos = soff + 10u + static_cast<size_t>(covIdx) * 2u;
            if (!inRange(setOffPos, 2u, table.size())) continue;
            const size_t setOff = soff + be16(table.data() + setOffPos);
            if (!inRange(setOff, 2u, table.size())) continue;
            const uint16_t pairCount = be16(table.data() + setOff);
            const size_t stride = 2u + pairRecSz;
            if (!inRange(setOff + 2u, static_cast<size_t>(pairCount) * stride, table.size())) continue;
            for (uint16_t p = 0; p < pairCount; ++p) {
                const size_t pOff = setOff + 2u + static_cast<size_t>(p) * stride;
                if (be16(table.data() + pOff) == glyphs[secondIdx]) {
                    readValueRecord(table, pOff + 2u, vf1, d1);
                    readValueRecord(table, pOff + 2u + sz1, vf2, d2);
                    matched = true;
                    break;
                }
            }
        } else if (fmt == 2u) {
            if (!inRange(soff, 16u, table.size())) return;
            const size_t c1Off = soff + be16(table.data() + soff + 8u);
            const size_t c2Off = soff + be16(table.data() + soff + 10u);
            const uint16_t c1Count = be16(table.data() + soff + 12u);
            const uint16_t c2Count = be16(table.data() + soff + 14u);
            const uint16_t c1 = lookupClass(table, c1Off, glyphs[firstIdx]);
            const uint16_t c2 = lookupClass(table, c2Off, glyphs[secondIdx]);
            if (c1 >= c1Count || c2 >= c2Count) continue;
            const size_t recOff = soff + 16u + (static_cast<size_t>(c1) * static_cast<size_t>(c2Count) + static_cast<size_t>(c2)) * pairRecSz;
            if (inRange(recOff, pairRecSz, table.size())) {
                readValueRecord(table, recOff, vf1, d1);
                readValueRecord(table, recOff + sz1, vf2, d2);
                matched = true;
            }
        } else {
            return;
        }
        if (matched) {
            out[firstIdx].xPlacement += static_cast<float>(d1.xPlacement);
            out[firstIdx].yPlacement += static_cast<float>(d1.yPlacement);
            out[firstIdx].xAdvance += static_cast<float>(d1.xAdvance);
            out[secondIdx].xPlacement += static_cast<float>(d2.xPlacement);
            out[secondIdx].yPlacement += static_cast<float>(d2.yPlacement);
            out[secondIdx].xAdvance += static_cast<float>(d2.xAdvance);
        }
    }
}

void applyMarkToBase(
    const std::vector<uint8_t>& table,
    size_t soff,
    const std::vector<uint16_t>& glyphs,
    const std::vector<float>& penUnitsX,
    const std::vector<uint8_t>& isMark,
    std::vector<GposOffset>& out
) noexcept {
    if (!inRange(soff, 12u, table.size())) return;
    if (be16(table.data() + soff) != 1u) return;
    const size_t markCovOff = soff + be16(table.data() + soff + 2u);
    const size_t baseCovOff = soff + be16(table.data() + soff + 4u);
    const uint16_t markClassCount = be16(table.data() + soff + 6u);
    const size_t markArrOff = soff + be16(table.data() + soff + 8u);
    const size_t baseArrOff = soff + be16(table.data() + soff + 10u);
    if (markClassCount == 0u || !inRange(markArrOff, 2u, table.size()) || !inRange(baseArrOff, 2u, table.size())) {
        return;
    }

    const uint16_t markCount = be16(table.data() + markArrOff);
    const uint16_t baseCount = be16(table.data() + baseArrOff);
    if (!inRange(markArrOff + 2u, static_cast<size_t>(markCount) * 4u, table.size())) return;
    if (static_cast<size_t>(baseCount) > (table.size() / 2u) / static_cast<size_t>(markClassCount)) return;
    if (!inRange(baseArrOff + 2u, static_cast<size_t>(baseCount) * static_cast<size_t>(markClassCount) * 2u, table.size())) {
        return;
    }

    for (size_t i = 1u; i < glyphs.size(); ++i) {
        const int32_t mCov = findCoverageIndex(table, markCovOff, glyphs[i]);
        if (mCov < 0 || mCov >= static_cast<int32_t>(markCount)) continue;

        // Walk backward to the nearest non-mark base glyph
        size_t bIdx = i;
        bool foundBase = false;
        while (bIdx > 0u) {
            --bIdx;
            if (!isMark[bIdx]) {
                foundBase = true;
                break;
            }
        }
        if (!foundBase) continue;

        const int32_t bCov = findCoverageIndex(table, baseCovOff, glyphs[bIdx]);
        if (bCov < 0 || bCov >= static_cast<int32_t>(baseCount)) continue;

        const size_t markRecOff = markArrOff + 2u + static_cast<size_t>(mCov) * 4u;
        const uint16_t markClass = be16(table.data() + markRecOff);
        const uint16_t mAnchorRel = be16(table.data() + markRecOff + 2u);
        if (markClass >= markClassCount || mAnchorRel == 0u) continue;

        const size_t baseAnchorPtr = baseArrOff + 2u +
            (static_cast<size_t>(bCov) * static_cast<size_t>(markClassCount) + static_cast<size_t>(markClass)) * 2u;
        const uint16_t bAnchorRel = be16(table.data() + baseAnchorPtr);
        if (bAnchorRel == 0u) continue;

        float mx = 0.0f, my = 0.0f, bx = 0.0f, by = 0.0f;
        if (!readAnchor(table, markArrOff + mAnchorRel, mx, my)) continue;
        if (!readAnchor(table, baseArrOff + bAnchorRel, bx, by)) continue;

        float baseAbsX = 0.0f, baseAbsY = 0.0f;
        computeAbsolutePenOffset(bIdx, penUnitsX, out, baseAbsX, baseAbsY);
        out[i].xPlacement = (baseAbsX + bx - mx) - penUnitsX[i];
        out[i].yPlacement = baseAbsY + by - my;
        out[i].attachTarget = static_cast<int32_t>(bIdx);
    }
}

void applyMarkToMark(
    const std::vector<uint8_t>& table,
    size_t soff,
    const std::vector<uint16_t>& glyphs,
    const std::vector<float>& penUnitsX,
    std::vector<GposOffset>& out
) noexcept {
    if (!inRange(soff, 12u, table.size())) return;
    if (be16(table.data() + soff) != 1u) return;
    const size_t mark1CovOff = soff + be16(table.data() + soff + 2u);
    const size_t mark2CovOff = soff + be16(table.data() + soff + 4u);
    const uint16_t markClassCount = be16(table.data() + soff + 6u);
    const size_t mark1ArrOff = soff + be16(table.data() + soff + 8u);
    const size_t mark2ArrOff = soff + be16(table.data() + soff + 10u);
    if (markClassCount == 0u || !inRange(mark1ArrOff, 2u, table.size()) || !inRange(mark2ArrOff, 2u, table.size())) {
        return;
    }

    const uint16_t mark1Count = be16(table.data() + mark1ArrOff);
    const uint16_t mark2Count = be16(table.data() + mark2ArrOff);
    if (!inRange(mark1ArrOff + 2u, static_cast<size_t>(mark1Count) * 4u, table.size())) return;
    if (static_cast<size_t>(mark2Count) > (table.size() / 2u) / static_cast<size_t>(markClassCount)) return;
    if (!inRange(mark2ArrOff + 2u, static_cast<size_t>(mark2Count) * static_cast<size_t>(markClassCount) * 2u, table.size())) {
        return;
    }

    for (size_t i = 1u; i < glyphs.size(); ++i) {
        const int32_t m1Cov = findCoverageIndex(table, mark1CovOff, glyphs[i]);
        if (m1Cov < 0 || m1Cov >= static_cast<int32_t>(mark1Count)) continue;
        const size_t prevIdx = i - 1u;
        const int32_t m2Cov = findCoverageIndex(table, mark2CovOff, glyphs[prevIdx]);
        if (m2Cov < 0 || m2Cov >= static_cast<int32_t>(mark2Count)) continue;

        const size_t mark1RecOff = mark1ArrOff + 2u + static_cast<size_t>(m1Cov) * 4u;
        const uint16_t markClass = be16(table.data() + mark1RecOff);
        const uint16_t m1AnchorRel = be16(table.data() + mark1RecOff + 2u);
        if (markClass >= markClassCount || m1AnchorRel == 0u) continue;

        const size_t m2AnchorPtr = mark2ArrOff + 2u +
            (static_cast<size_t>(m2Cov) * static_cast<size_t>(markClassCount) + static_cast<size_t>(markClass)) * 2u;
        const uint16_t m2AnchorRel = be16(table.data() + m2AnchorPtr);
        if (m2AnchorRel == 0u) continue;

        float m1x = 0.0f, m1y = 0.0f, m2x = 0.0f, m2y = 0.0f;
        if (!readAnchor(table, mark1ArrOff + m1AnchorRel, m1x, m1y)) continue;
        if (!readAnchor(table, mark2ArrOff + m2AnchorRel, m2x, m2y)) continue;

        float baseAbsX = 0.0f, baseAbsY = 0.0f;
        computeAbsolutePenOffset(prevIdx, penUnitsX, out, baseAbsX, baseAbsY);
        out[i].xPlacement = (baseAbsX + m2x - m1x) - penUnitsX[i];
        out[i].yPlacement = baseAbsY + m2y - m1y;
        out[i].attachTarget = static_cast<int32_t>(prevIdx);
    }
}

} // namespace

void NokiaGposTable::clear() {
    table_.clear();
    lookups_.clear();
    orderedLookups_.clear();
    rtlLookups_.clear();
}

bool NokiaGposTable::parseFromFont(const uint8_t* fontBytes, size_t fontSize) {
    clear();
    if (!fontBytes || fontSize < 12u) return false;
    const uint16_t numTables = be16(fontBytes + 4u);
    if (!inRange(12u, static_cast<size_t>(numTables) * 16u, fontSize)) return false;

    size_t gposOff = 0u, gposLen = 0u;
    for (uint16_t i = 0; i < numTables; ++i) {
        const uint8_t* rec = fontBytes + 12u + static_cast<size_t>(i) * 16u;
        if (tagEquals(rec, "GPOS")) {
            gposOff = be32(rec + 8u);
            gposLen = be32(rec + 12u);
            break;
        }
    }
    if (gposOff == 0u || gposLen < 10u || !inRange(gposOff, gposLen, fontSize)) return false;
    table_.assign(fontBytes + gposOff, fontBytes + gposOff + gposLen);

    const uint16_t featListOff = be16(table_.data() + 6u);
    const uint16_t lookupListOff = be16(table_.data() + 8u);
    if (!inRange(lookupListOff, 2u, table_.size()) || !inRange(featListOff, 2u, table_.size())) {
        clear();
        return false;
    }

    const uint16_t lookupCount = be16(table_.data() + lookupListOff);
    if (!inRange(lookupListOff + 2u, static_cast<size_t>(lookupCount) * 2u, table_.size())) {
        clear();
        return false;
    }

    lookups_.resize(lookupCount);
    for (uint16_t i = 0; i < lookupCount; ++i) {
        const uint16_t rel = be16(table_.data() + lookupListOff + 2u + static_cast<size_t>(i) * 2u);
        const size_t loff = lookupListOff + rel;
        if (!inRange(loff, 6u, table_.size())) continue;
        const uint16_t ltype = be16(table_.data() + loff);
        const uint16_t lflag = be16(table_.data() + loff + 2u);
        const uint16_t subCount = be16(table_.data() + loff + 4u);
        if (!inRange(loff + 6u, static_cast<size_t>(subCount) * 2u, table_.size())) continue;
        lookups_[i].type = ltype;
        lookups_[i].flag = lflag;
        for (uint16_t s = 0; s < subCount; ++s) {
            const uint16_t sRel = be16(table_.data() + loff + 6u + static_cast<size_t>(s) * 2u);
            size_t soff = loff + sRel;
            if (ltype == 9u) {
                if (!inRange(soff, 8u, table_.size())) continue;
                if (be16(table_.data() + soff) != 1u) continue;
                const uint16_t extType = be16(table_.data() + soff + 2u);
                const uint32_t extOff = be32(table_.data() + soff + 4u);
                if (extOff >= table_.size() - soff) continue;
                lookups_[i].type = extType;
                soff += extOff;
            }
            if (soff < table_.size()) {
                lookups_[i].subtableOffsets.push_back(soff);
            }
        }
    }

    const uint16_t featCount = be16(table_.data() + featListOff);
    if (!inRange(featListOff + 2u, static_cast<size_t>(featCount) * 6u, table_.size())) return true;

    auto collect = [&](const char* targetTag, std::vector<uint16_t>& outList, std::unordered_set<uint16_t>& seen) {
        for (uint16_t f = 0; f < featCount; ++f) {
            const uint8_t* rec = table_.data() + featListOff + 2u + static_cast<size_t>(f) * 6u;
            if (!tagEquals(rec, targetTag)) continue;
            const size_t fOff = featListOff + be16(rec + 4u);
            if (!inRange(fOff, 4u, table_.size())) continue;
            const uint16_t lCount = be16(table_.data() + fOff + 2u);
            if (!inRange(fOff + 4u, static_cast<size_t>(lCount) * 2u, table_.size())) continue;
            for (uint16_t k = 0; k < lCount; ++k) {
                const uint16_t idx = be16(table_.data() + fOff + 4u + static_cast<size_t>(k) * 2u);
                if (idx < lookups_.size() && seen.insert(idx).second) {
                    outList.push_back(idx);
                }
            }
        }
    };

    static constexpr const char* kCommonFeats[] = { "dist", "kern", "abvm", "blwm", "mark", "mkmk" };
    static constexpr const char* kRtlFeats[] = { "kern", "mark", "mkmk" };

    std::unordered_set<uint16_t> seenCommon;
    std::unordered_set<uint16_t> seenRtl;
    for (const char* tag : kCommonFeats) collect(tag, orderedLookups_, seenCommon);
    for (const char* tag : kRtlFeats) collect(tag, rtlLookups_, seenRtl);
    return true;
}

void NokiaGposTable::apply(
    const std::vector<uint16_t>& glyphs,
    const std::vector<float>& advUnits,
    const std::vector<uint8_t>& isMark,
    bool isRtlScript,
    std::vector<GposOffset>& outOffsets
) const {
    outOffsets.assign(glyphs.size(), GposOffset{});
    if (table_.empty() || glyphs.empty() || advUnits.size() != glyphs.size() || isMark.size() != glyphs.size()) {
        return;
    }

    const auto& order = isRtlScript ? rtlLookups_ : orderedLookups_;
    if (order.empty()) return;

    std::vector<float> penUnitsX(glyphs.size(), 0.0f);
    auto rebuildPens = [&]() {
        float pen = 0.0f;
        for (size_t i = 0; i < glyphs.size(); ++i) {
            penUnitsX[i] = pen;
            pen += advUnits[i] + outOffsets[i].xAdvance;
        }
    };
    rebuildPens();

    for (uint16_t lIdx : order) {
        if (lIdx >= lookups_.size()) continue;
        const auto& lk = lookups_[lIdx];
        const bool ignoreMarks = (lk.flag & 0x0008u) != 0u;
        for (size_t soff : lk.subtableOffsets) {
            switch (lk.type) {
                case 1u:
                    applySinglePos(table_, soff, glyphs, isMark, ignoreMarks, outOffsets);
                    rebuildPens();
                    break;
                case 2u:
                    applyPairPos(table_, soff, glyphs, isMark, ignoreMarks, isRtlScript, outOffsets);
                    rebuildPens();
                    break;
                case 4u:
                    applyMarkToBase(table_, soff, glyphs, penUnitsX, isMark, outOffsets);
                    break;
                case 6u:
                    applyMarkToMark(table_, soff, glyphs, penUnitsX, outOffsets);
                    break;
                default:
                    break;
            }
        }
    }
}

} // namespace nokia
