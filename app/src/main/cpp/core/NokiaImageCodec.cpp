#include "NokiaImageCodec.hpp"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <limits>
#include <system_error>

#if defined(__clang__) || defined(__GNUC__)
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wall"
#pragma GCC diagnostic ignored "-Wextra"
#pragma GCC diagnostic ignored "-Wpedantic"
#if defined(__clang__)
#pragma GCC diagnostic ignored "-Wmissing-field-initializers"
#pragma GCC diagnostic ignored "-Wunused-function"
#endif
#endif

#define STBI_ONLY_JPEG
#define STBI_ONLY_PNG
#define STBI_ONLY_BMP
#define STBI_ONLY_GIF
#define STBI_NO_LINEAR
#define STBI_NO_HDR
#define STBI_NO_STDIO
#define STB_IMAGE_IMPLEMENTATION
#include "../third_party/stb_image.h"

#define STBI_WRITE_NO_STDIO
#define STB_IMAGE_WRITE_IMPLEMENTATION
#include "../third_party/stb_image_write.h"

#if defined(__clang__) || defined(__GNUC__)
#pragma GCC diagnostic pop
#endif

namespace nokia {

namespace {

void setErr(std::string* outError, const char* msg) {
    if (outError != nullptr) {
        *outError = msg != nullptr ? msg : "Unknown image codec error";
    }
}

std::string stripFileScheme(const std::string& rawPath) {
    if (rawPath.size() >= 7 && rawPath.compare(0, 7, "file://") == 0) {
        return rawPath.substr(7);
    }
    return rawPath;
}

uint16_t readU16(const uint8_t* p, bool bigEndian) noexcept {
    return bigEndian
        ? static_cast<uint16_t>((static_cast<uint16_t>(p[0]) << 8) | p[1])
        : static_cast<uint16_t>(static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8));
}

uint32_t readU32(const uint8_t* p, bool bigEndian) noexcept {
    return bigEndian
        ? ((static_cast<uint32_t>(p[0]) << 24) |
           (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) |
           static_cast<uint32_t>(p[3]))
        : (static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24));
}

/**
 * Bounds-checked JPEG APP1 EXIF Orientation tag (0x0112) reader.
 * Returns 1 (normal) for non-JPEG buffers or missing/malformed EXIF headers.
 */
int readJpegExifOrientation(const uint8_t* data, size_t size) noexcept {
    if (data == nullptr || size < 4 || data[0] != 0xFFu || data[1] != 0xD8u) {
        return 1;
    }
    size_t pos = 2;
    while (pos + 4 <= size) {
        if (data[pos] != 0xFFu) break;
        while (pos < size && data[pos] == 0xFFu) ++pos;
        if (pos >= size) break;
        const uint8_t marker = data[pos++];
        if (marker == 0xDAu || marker == 0xD9u) break; // SOS or EOI
        if (marker == 0x01u || (marker >= 0xD0u && marker <= 0xD7u)) continue;
        if (pos + 2 > size) break;
        const size_t segLen = static_cast<size_t>(readU16(data + pos, true));
        if (segLen < 2 || pos + segLen > size) break;
        const size_t segStart = pos + 2;
        const size_t segPayloadLen = segLen - 2;

        if (marker == 0xE1u && segPayloadLen >= 14 &&
            std::memcmp(data + segStart, "Exif\0\0", 6) == 0) {
            const uint8_t* tiff = data + segStart + 6;
            const size_t tiffLen = segPayloadLen - 6;
            if (tiffLen < 8) return 1;
            const bool bigEndian = (tiff[0] == 'M' && tiff[1] == 'M');
            const bool littleEndian = (tiff[0] == 'I' && tiff[1] == 'I');
            if (!bigEndian && !littleEndian) return 1;
            if (readU16(tiff + 2, bigEndian) != 0x002Au) return 1;
            const uint32_t ifdOffset = readU32(tiff + 4, bigEndian);
            if (ifdOffset < 8 || static_cast<size_t>(ifdOffset) + 2 > tiffLen) return 1;
            const size_t ifdPos = static_cast<size_t>(ifdOffset);
            const uint16_t entryCount = readU16(tiff + ifdPos, bigEndian);
            for (uint16_t i = 0; i < entryCount; ++i) {
                const size_t entryPos = ifdPos + 2 + static_cast<size_t>(i) * 12;
                if (entryPos + 12 > tiffLen) break;
                const uint16_t tag = readU16(tiff + entryPos, bigEndian);
                if (tag == 0x0112u) {
                    const uint16_t type = readU16(tiff + entryPos + 2, bigEndian);
                    const uint32_t count = readU32(tiff + entryPos + 4, bigEndian);
                    if (type == 3u && count == 1u) {
                        const int orient = static_cast<int>(readU16(tiff + entryPos + 8, bigEndian));
                        return (orient >= 1 && orient <= 8) ? orient : 1;
                    }
                    return 1;
                }
            }
            return 1;
        }
        pos += segLen;
    }
    return 1;
}

void applyExifOrientation(NokiaDecodedImage& img, int orientation) {
    if (img.empty() || orientation <= 1 || orientation > 8) return;
    const int32_t sw = img.width;
    const int32_t sh = img.height;
    const bool swap = (orientation >= 5 && orientation <= 8);
    const int32_t dw = swap ? sh : sw;
    const int32_t dh = swap ? sw : sh;
    std::vector<uint32_t> dst(static_cast<size_t>(dw) * static_cast<size_t>(dh));
    for (int32_t sy = 0; sy < sh; ++sy) {
        const uint32_t* srcRow = img.rgbaPixels.data() + static_cast<size_t>(sy) * static_cast<size_t>(sw);
        for (int32_t sx = 0; sx < sw; ++sx) {
            int32_t dx = sx;
            int32_t dy = sy;
            switch (orientation) {
                case 2: dx = sw - 1 - sx; dy = sy;          break; // Flip H
                case 3: dx = sw - 1 - sx; dy = sh - 1 - sy; break; // Rotate 180
                case 4: dx = sx;          dy = sh - 1 - sy; break; // Flip V
                case 5: dx = sy;          dy = sx;          break; // Transpose
                case 6: dx = sh - 1 - sy; dy = sx;          break; // Rotate 90 CW
                case 7: dx = sh - 1 - sy; dy = sw - 1 - sx; break; // Transverse
                case 8: dx = sy;          dy = sw - 1 - sx; break; // Rotate 270 CW
                default: break;
            }
            dst[static_cast<size_t>(dy) * static_cast<size_t>(dw) + static_cast<size_t>(dx)] = srcRow[sx];
        }
    }
    img.width = dw;
    img.height = dh;
    img.rgbaPixels.swap(dst);
}

void writeByteVecCallback(void* context, void* data, int size) {
    if (context == nullptr || data == nullptr || size <= 0) return;
    auto* vec = static_cast<std::vector<uint8_t>*>(context);
    const auto* bytes = static_cast<const uint8_t*>(data);
    vec->insert(vec->end(), bytes, bytes + static_cast<size_t>(size));
}

bool packTightRgba(
    const uint32_t* src,
    int32_t stridePx,
    int32_t width,
    int32_t height,
    std::vector<uint32_t>& tempBuf,
    const uint32_t*& outPtr,
    std::string* outError
) {
    if (src == nullptr || width <= 0 || height <= 0 || stridePx < width) {
        setErr(outError, "Invalid RGBA buffer dimensions");
        return false;
    }
    if (width > NokiaImageCodec::kMaxDimension || height > NokiaImageCodec::kMaxDimension) {
        setErr(outError, "Image dimensions exceed limit");
        return false;
    }
    const uint64_t totalPx = static_cast<uint64_t>(width) * static_cast<uint64_t>(height);
    if (totalPx == 0 || totalPx > NokiaImageCodec::kMaxDecodedPixels) {
        setErr(outError, "Image pixel count exceeds memory limit");
        return false;
    }
    if (stridePx == width) {
        outPtr = src;
        return true;
    }
    tempBuf.resize(static_cast<size_t>(totalPx));
    for (int32_t y = 0; y < height; ++y) {
        std::memcpy(
            tempBuf.data() + static_cast<size_t>(y) * static_cast<size_t>(width),
            src + static_cast<size_t>(y) * static_cast<size_t>(stridePx),
            static_cast<size_t>(width) * sizeof(uint32_t)
        );
    }
    outPtr = tempBuf.data();
    return true;
}

} // namespace

bool NokiaImageCodec::downsampleRgba(
    const uint32_t* srcRgba,
    int32_t srcStridePx,
    int32_t srcW,
    int32_t srcH,
    int32_t maxDim,
    NokiaDecodedImage& out
) {
    out.clear();
    if (srcRgba == nullptr || srcW <= 0 || srcH <= 0 || srcStridePx < srcW || maxDim <= 0) {
        return false;
    }
    if (srcW <= maxDim && srcH <= maxDim) {
        const size_t totalPx = static_cast<size_t>(srcW) * static_cast<size_t>(srcH);
        out.width = srcW;
        out.height = srcH;
        out.rgbaPixels.resize(totalPx);
        for (int32_t y = 0; y < srcH; ++y) {
            std::memcpy(
                out.rgbaPixels.data() + static_cast<size_t>(y) * static_cast<size_t>(srcW),
                srcRgba + static_cast<size_t>(y) * static_cast<size_t>(srcStridePx),
                static_cast<size_t>(srcW) * sizeof(uint32_t)
            );
        }
        return true;
    }

    const double scale = static_cast<double>(maxDim) / static_cast<double>(std::max(srcW, srcH));
    const int32_t dstW = std::max(1, static_cast<int32_t>(std::lround(static_cast<double>(srcW) * scale)));
    const int32_t dstH = std::max(1, static_cast<int32_t>(std::lround(static_cast<double>(srcH) * scale)));
    out.width = dstW;
    out.height = dstH;
    out.rgbaPixels.resize(static_cast<size_t>(dstW) * static_cast<size_t>(dstH));

    // Area-box average for crisp alias-free downsampling on small feature-phone screens
    for (int32_t dy = 0; dy < dstH; ++dy) {
        const int32_t y0 = static_cast<int32_t>((static_cast<int64_t>(dy) * srcH) / dstH);
        const int32_t y1 = std::min(srcH, std::max(y0 + 1, static_cast<int32_t>((static_cast<int64_t>(dy + 1) * srcH) / dstH)));
        uint32_t* dstRow = out.rgbaPixels.data() + static_cast<size_t>(dy) * static_cast<size_t>(dstW);
        for (int32_t dx = 0; dx < dstW; ++dx) {
            const int32_t x0 = static_cast<int32_t>((static_cast<int64_t>(dx) * srcW) / dstW);
            const int32_t x1 = std::min(srcW, std::max(x0 + 1, static_cast<int32_t>((static_cast<int64_t>(dx + 1) * srcW) / dstW)));
            uint64_t sumR = 0;
            uint64_t sumG = 0;
            uint64_t sumB = 0;
            uint64_t sumA = 0;
            uint64_t count = 0;
            for (int32_t sy = y0; sy < y1; ++sy) {
                const uint32_t* srcRow = srcRgba + static_cast<size_t>(sy) * static_cast<size_t>(srcStridePx);
                for (int32_t sx = x0; sx < x1; ++sx) {
                    const uint32_t p = srcRow[sx];
                    sumR += (p & 0xFFu);
                    sumG += ((p >> 8) & 0xFFu);
                    sumB += ((p >> 16) & 0xFFu);
                    sumA += ((p >> 24) & 0xFFu);
                    ++count;
                }
            }
            const uint32_t r = static_cast<uint32_t>(sumR / count);
            const uint32_t g = static_cast<uint32_t>(sumG / count);
            const uint32_t b = static_cast<uint32_t>(sumB / count);
            const uint32_t a = static_cast<uint32_t>(sumA / count);
            dstRow[dx] = r | (g << 8) | (b << 16) | (a << 24);
        }
    }
    return true;
}

bool NokiaImageCodec::decodeMemory(
    const uint8_t* data,
    size_t size,
    int32_t maxDim,
    NokiaDecodedImage& out,
    std::string* outError
) {
    out.clear();
    if (data == nullptr || size == 0) {
        setErr(outError, "Empty image buffer");
        return false;
    }
    if (size > kMaxFileBytes || size > static_cast<size_t>(std::numeric_limits<int>::max())) {
        setErr(outError, "Image file exceeds maximum size");
        return false;
    }

    int infoW = 0;
    int infoH = 0;
    int infoComp = 0;
    if (!stbi_info_from_memory(data, static_cast<int>(size), &infoW, &infoH, &infoComp)) {
        setErr(outError, "Unsupported or corrupted image data");
        return false;
    }
    if (infoW <= 0 || infoH <= 0 || infoW > kMaxDimension || infoH > kMaxDimension) {
        setErr(outError, "Image dimensions exceed limit");
        return false;
    }
    const uint64_t totalPx = static_cast<uint64_t>(infoW) * static_cast<uint64_t>(infoH);
    if (totalPx == 0 || totalPx > kMaxDecodedPixels) {
        setErr(outError, "Image pixel count exceeds memory limit");
        return false;
    }

    int decW = 0;
    int decH = 0;
    int decComp = 0;
    unsigned char* raw = stbi_load_from_memory(data, static_cast<int>(size), &decW, &decH, &decComp, 4);
    if (raw == nullptr || decW <= 0 || decH <= 0) {
        if (raw != nullptr) stbi_image_free(raw);
        setErr(outError, stbi_failure_reason() != nullptr ? stbi_failure_reason() : "Image decode failed");
        return false;
    }
    if (decW > kMaxDimension || decH > kMaxDimension ||
        static_cast<uint64_t>(decW) * static_cast<uint64_t>(decH) > kMaxDecodedPixels) {
        stbi_image_free(raw);
        setErr(outError, "Decoded image exceeds memory limit");
        return false;
    }

    const int exifOrientation = readJpegExifOrientation(data, size);

    const size_t pxCount = static_cast<size_t>(decW) * static_cast<size_t>(decH);
    bool ok = false;
    if (maxDim > 0 && (decW > maxDim || decH > maxDim)) {
        std::vector<uint32_t> tmp(pxCount);
        std::memcpy(tmp.data(), raw, pxCount * sizeof(uint32_t));
        ok = downsampleRgba(tmp.data(), decW, decW, decH, maxDim, out);
    } else {
        out.width = decW;
        out.height = decH;
        out.rgbaPixels.resize(pxCount);
        std::memcpy(out.rgbaPixels.data(), raw, pxCount * sizeof(uint32_t));
        ok = true;
    }
    stbi_image_free(raw);
    if (!ok) {
        out.clear();
        setErr(outError, "Failed to finalize decoded image");
        return false;
    }
    if (exifOrientation > 1) {
        applyExifOrientation(out, exifOrientation);
    }
    return true;
}

bool NokiaImageCodec::decodeFile(
    const std::string& path,
    int32_t maxDim,
    NokiaDecodedImage& out,
    std::string* outError
) {
    out.clear();
    const std::string cleanPath = stripFileScheme(path);
    if (cleanPath.empty()) {
        setErr(outError, "Empty image path");
        return false;
    }

    std::error_code ec;
    const auto fileSize = std::filesystem::file_size(cleanPath, ec);
    if (ec) {
        setErr(outError, "Image file not accessible");
        return false;
    }
    if (fileSize == 0 || fileSize > kMaxFileBytes) {
        setErr(outError, "Image file size out of range");
        return false;
    }

    std::ifstream in(cleanPath, std::ios::binary);
    if (!in.is_open()) {
        setErr(outError, "Unable to open image file");
        return false;
    }
    std::vector<uint8_t> bytes(static_cast<size_t>(fileSize));
    if (!in.read(reinterpret_cast<char*>(bytes.data()), static_cast<std::streamsize>(fileSize))) {
        setErr(outError, "Unable to read image file");
        return false;
    }
    return decodeMemory(bytes.data(), bytes.size(), maxDim, out, outError);
}

bool NokiaImageCodec::encodeJpegToMemory(
    const uint32_t* rgbaPixels,
    int32_t stridePx,
    int32_t width,
    int32_t height,
    int32_t quality,
    std::vector<uint8_t>& outJpeg,
    std::string* outError
) {
    outJpeg.clear();
    std::vector<uint32_t> tight;
    const uint32_t* srcPtr = nullptr;
    if (!packTightRgba(rgbaPixels, stridePx, width, height, tight, srcPtr, outError)) {
        return false;
    }
    const uint32_t* encodePtr = srcPtr;
    const size_t totalPx = static_cast<size_t>(width) * static_cast<size_t>(height);
    bool hasAlpha = false;
    for (size_t i = 0; i < totalPx; ++i) {
        if (((srcPtr[i] >> 24) & 0xFFu) < 255u) {
            hasAlpha = true;
            break;
        }
    }
    std::vector<uint32_t> flattened;
    if (hasAlpha) {
        // Composite translucent pixels (e.g. PNG sources) over opaque white before JPEG encoding
        flattened.resize(totalPx);
        for (size_t i = 0; i < totalPx; ++i) {
            const uint32_t p = srcPtr[i];
            const uint32_t a = (p >> 24) & 0xFFu;
            const uint32_t inv = 255u - a;
            const uint32_t r = ((p & 0xFFu) * a + 255u * inv) / 255u;
            const uint32_t g = (((p >> 8) & 0xFFu) * a + 255u * inv) / 255u;
            const uint32_t b = (((p >> 16) & 0xFFu) * a + 255u * inv) / 255u;
            flattened[i] = r | (g << 8) | (b << 16) | 0xFF000000u;
        }
        encodePtr = flattened.data();
    }
    const int clampedQ = std::clamp(quality, 1, 100);
    const int ok = stbi_write_jpg_to_func(
        writeByteVecCallback,
        &outJpeg,
        width,
        height,
        4,
        encodePtr,
        clampedQ
    );
    if (!ok || outJpeg.empty()) {
        outJpeg.clear();
        setErr(outError, "JPEG encoding failed");
        return false;
    }
    return true;
}

bool NokiaImageCodec::encodePngToMemory(
    const uint32_t* rgbaPixels,
    int32_t stridePx,
    int32_t width,
    int32_t height,
    std::vector<uint8_t>& outPng,
    std::string* outError
) {
    outPng.clear();
    std::vector<uint32_t> tight;
    const uint32_t* srcPtr = nullptr;
    if (!packTightRgba(rgbaPixels, stridePx, width, height, tight, srcPtr, outError)) {
        return false;
    }
    const int ok = stbi_write_png_to_func(
        writeByteVecCallback,
        &outPng,
        width,
        height,
        4,
        srcPtr,
        width * 4
    );
    if (!ok || outPng.empty()) {
        outPng.clear();
        setErr(outError, "PNG encoding failed");
        return false;
    }
    return true;
}

bool NokiaImageCodec::saveJpegToFile(
    const std::string& path,
    const uint32_t* rgbaPixels,
    int32_t stridePx,
    int32_t width,
    int32_t height,
    int32_t quality,
    std::string* outError
) {
    const std::string cleanPath = stripFileScheme(path);
    if (cleanPath.empty()) {
        setErr(outError, "Empty output path");
        return false;
    }
    std::vector<uint8_t> jpeg;
    if (!encodeJpegToMemory(rgbaPixels, stridePx, width, height, quality, jpeg, outError)) {
        return false;
    }

    const std::filesystem::path target(cleanPath);
    const std::filesystem::path tmp(cleanPath + ".tmp");
    {
        std::ofstream out(tmp, std::ios::binary | std::ios::trunc);
        if (!out.is_open()) {
            setErr(outError, "Unable to create temporary image file");
            return false;
        }
        out.write(reinterpret_cast<const char*>(jpeg.data()), static_cast<std::streamsize>(jpeg.size()));
        out.flush();
        if (!out.good()) {
            out.close();
            std::error_code rmEc;
            std::filesystem::remove(tmp, rmEc);
            setErr(outError, "Failed while writing JPEG data");
            return false;
        }
    }

    std::error_code ec;
    std::filesystem::rename(tmp, target, ec);
    if (ec) {
        // Fallback if destination already exists on platforms where rename may fail
        std::error_code rmTargetEc;
        std::filesystem::remove(target, rmTargetEc);
        ec.clear();
        std::filesystem::rename(tmp, target, ec);
        if (ec) {
            std::error_code rmTmpEc;
            std::filesystem::remove(tmp, rmTmpEc);
            setErr(outError, "Failed to finalize saved JPEG file");
            return false;
        }
    }
    return true;
}

bool NokiaImageCodec::inflateRawDeflate(
    const uint8_t* src,
    size_t srcLen,
    std::vector<uint8_t>& outBytes
) {
    outBytes.clear();
    if (src == nullptr || srcLen == 0u || srcLen > static_cast<size_t>(std::numeric_limits<int>::max())) {
        return false;
    }
    int outLen = 0;
    char* raw = stbi_zlib_decode_noheader_malloc(
        reinterpret_cast<const char*>(src),
        static_cast<int>(srcLen),
        &outLen
    );
    if (raw == nullptr || outLen < 0) {
        if (raw != nullptr) stbi_image_free(raw);
        return false;
    }
    outBytes.assign(reinterpret_cast<const uint8_t*>(raw), reinterpret_cast<const uint8_t*>(raw) + static_cast<size_t>(outLen));
    stbi_image_free(raw);
    return true;
}

} // namespace nokia
