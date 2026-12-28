#include "ChromiumMemoryPolicy.hpp"

#include <sstream>

namespace nokia::browser {

BrowserMemoryPolicy ChromiumMemoryPolicy::defaultForRamMb(int32_t systemRamMb) noexcept {
    BrowserMemoryPolicy p;
    p.targetSystemRamMb = systemRamMb;
    if (systemRamMb <= 512) {
        p.maxActiveRenderers = 1;
        p.maxCachedTabs = 1;
        p.v8HeapLimitMb = 96;
        p.decodedImageCacheMb = 16;
        p.diskCacheMb = 24;
        p.bfCacheEntries = 0;
        p.preloadPages = false;
        p.gpuRasterization = false;
        p.purgeInactiveRenderers = true;
    } else if (systemRamMb <= 1024) {
        p.maxActiveRenderers = 2;
        p.maxCachedTabs = 2;
        p.v8HeapLimitMb = 160;
        p.decodedImageCacheMb = 32;
        p.diskCacheMb = 48;
        p.bfCacheEntries = 1;
        p.preloadPages = false;
        p.gpuRasterization = true;
        p.purgeInactiveRenderers = true;
    } else {
        p.maxActiveRenderers = 3;
        p.maxCachedTabs = 3;
        p.v8HeapLimitMb = 256;
        p.decodedImageCacheMb = 64;
        p.diskCacheMb = 96;
        p.bfCacheEntries = 2;
        p.preloadPages = false;
        p.gpuRasterization = true;
        p.purgeInactiveRenderers = false;
    }
    return p;
}

std::vector<std::string> ChromiumMemoryPolicy::buildCommandLineSwitches(
    const BrowserMemoryPolicy& policy,
    const BrowserSecurityPolicy& security
) {
    std::vector<std::string> flags;
    flags.emplace_back("--enable-spatial-navigation");
    flags.emplace_back("--renderer-process-limit=" + std::to_string(policy.maxActiveRenderers));
    flags.emplace_back("--js-flags=--max-old-space-size=" + std::to_string(policy.v8HeapLimitMb));
    flags.emplace_back("--disk-cache-size=" + std::to_string(static_cast<int64_t>(policy.diskCacheMb) * 1024 * 1024));
    flags.emplace_back("--mem-pressure-system-reserved-kb=98304");
    flags.emplace_back("--disable-background-networking");
    flags.emplace_back("--disable-component-update");
    flags.emplace_back("--disable-domain-reliability");
    flags.emplace_back("--disable-breakpad");

    if (!policy.preloadPages) {
        flags.emplace_back("--dns-prefetch-disable");
    }
    if (!policy.gpuRasterization) {
        flags.emplace_back("--disable-gpu-rasterization");
        flags.emplace_back("--num-raster-threads=1");
    }
    if (policy.bfCacheEntries <= 0) {
        flags.emplace_back("--disable-features=BackForwardCache,Prerender2,OptimizationHints");
    } else {
        flags.emplace_back("--disable-features=Prerender2,OptimizationHints");
    }

    // Security invariants: NEVER disable sandbox or certificate checks
    if (security.enableSiteIsolation) {
        flags.emplace_back("--site-per-process");
    }
    return flags;
}

std::string ChromiumMemoryPolicy::diagnosticSummary(const BrowserMemoryPolicy& policy) {
    std::ostringstream os;
    os << "RAM Target: " << policy.targetSystemRamMb << " MB | "
       << "Max Renderers: " << policy.maxActiveRenderers << " | "
       << "V8 Heap Cap: " << policy.v8HeapLimitMb << " MB | "
       << "Image Cache: " << policy.decodedImageCacheMb << " MB | "
       << "Disk Cache: " << policy.diskCacheMb << " MB | "
       << "BFCache: " << policy.bfCacheEntries;
    return os.str();
}

} // namespace nokia::browser
