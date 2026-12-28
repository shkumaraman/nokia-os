#include "NokiaDisplayEngine.hpp"
#include <algorithm>

namespace nokia {

DisplayMetrics NokiaDisplayEngine::computeViewport(
    int32_t physW,
    int32_t physH,
    int32_t densityDpi,
    int32_t targetLogicalW,
    int32_t targetLogicalH,
    ScaleMode mode
) {
    DisplayMetrics m;
    const int32_t pw = physW > 0 ? physW : 512;
    const int32_t ph = physH > 0 ? physH : 640;
    const int32_t dpi = densityDpi > 0 ? densityDpi : 240;
    const int32_t tw = targetLogicalW > 0 ? targetLogicalW : 128;
    const int32_t th = targetLogicalH > 0 ? targetLogicalH : 160;

    m.physicalW = pw;
    m.physicalH = ph;
    m.densityDpi = dpi;
    m.mode = mode;

    if (mode == ScaleMode::ADAPTIVE) {
        float density = static_cast<float>(dpi) / 160.0f;
        if (density < 1.0f) density = 1.0f;
        int32_t lw = static_cast<int32_t>(static_cast<float>(pw) / density + 0.5f);
        int32_t lh = static_cast<int32_t>(static_cast<float>(ph) / density + 0.5f);

        if (lw < tw) {
            const float k = static_cast<float>(tw) / static_cast<float>(lw > 0 ? lw : 1);
            lw = tw;
            lh = static_cast<int32_t>(static_cast<float>(lh) * k + 0.5f);
        }
        if (lh < th) {
            const float k = static_cast<float>(th) / static_cast<float>(lh > 0 ? lh : 1);
            lh = th;
            lw = static_cast<int32_t>(static_cast<float>(lw) * k + 0.5f);
        }

        m.logicalW = lw;
        m.logicalH = lh;
        m.vpX = 0;
        m.vpY = 0;
        m.vpW = pw;
        m.vpH = ph;
        m.scalePercent = static_cast<int32_t>((static_cast<float>(pw) * 100.0f) / static_cast<float>(lw) + 0.5f);
        return m;
    }

    ScaleMode effectiveMode = mode;
    if (effectiveMode == ScaleMode::INTEGER) {
        const int32_t sx = pw / tw;
        const int32_t sy = ph / th;
        const int32_t mult = std::min(sx, sy);
        if (mult < 1) {
            effectiveMode = ScaleMode::ASPECT_FIT;
        } else {
            const int32_t vw = tw * mult;
            const int32_t vh = th * mult;
            m.logicalW = tw;
            m.logicalH = th;
            m.vpW = vw;
            m.vpH = vh;
            m.vpX = (pw - vw) / 2;
            m.vpY = (ph - vh) / 2;
            m.scalePercent = mult * 100;
            return m;
        }
    }

    if (effectiveMode == ScaleMode::STRETCH) {
        m.logicalW = tw;
        m.logicalH = th;
        m.vpX = 0;
        m.vpY = 0;
        m.vpW = pw;
        m.vpH = ph;
        m.scalePercent = static_cast<int32_t>((static_cast<float>(pw) * 100.0f) / static_cast<float>(tw) + 0.5f);
        return m;
    }

    // ASPECT_FIT
    const float sx = static_cast<float>(pw) / static_cast<float>(tw);
    const float sy = static_cast<float>(ph) / static_cast<float>(th);
    const float s = std::min(sx, sy);
    const int32_t vw = std::clamp(static_cast<int32_t>(static_cast<float>(tw) * s + 0.5f), 1, pw);
    const int32_t vh = std::clamp(static_cast<int32_t>(static_cast<float>(th) * s + 0.5f), 1, ph);
    m.logicalW = tw;
    m.logicalH = th;
    m.vpW = vw;
    m.vpH = vh;
    m.vpX = (pw - vw) / 2;
    m.vpY = (ph - vh) / 2;
    m.scalePercent = static_cast<int32_t>(s * 100.0f + 0.5f);
    return m;
}

} // namespace nokia
