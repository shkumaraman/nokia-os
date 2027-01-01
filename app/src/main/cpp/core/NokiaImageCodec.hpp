#ifndef NOKIA_IMAGE_CODEC_HPP
#define NOKIA_IMAGE_CODEC_HPP

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

/**
 * Decoded tightly-packed little-endian RGBA_8888 image buffer
 * (byte order [R, G, B, A], matching NokiaFramebufferRenderer and NokiaPhotoEditorService).
 */
struct NokiaDecodedImage {
    int32_t width = 0;
    int32_t height = 0;
    std::vector<uint32_t> rgbaPixels;

    [[nodiscard]] bool empty() const noexcept {
        return width <= 0 || height <= 0 ||
               rgbaPixels.size() != static_cast<size_t>(width) * static_cast<size_t>(height);
    }

    void clear() noexcept {
        width = 0;
        height = 0;
        rgbaPixels.clear();
    }
};

/**
 * Pure C++20 image codec backed by vendored public-domain stb_image / stb_image_write.
 * Zero dependency on Android SDK, BitmapFactory, JNI, or external shared libraries.
 * Supports JPEG, PNG, BMP, and GIF decoding plus JPEG/PNG encoding with strict bounds checks.
 */
class NokiaImageCodec {
public:
    static constexpr int32_t kMaxDimension = 8192;
    static constexpr size_t kMaxFileBytes = 32u * 1024u * 1024u;
    static constexpr uint64_t kMaxDecodedPixels = 4096ULL * 4096ULL;
    static constexpr int32_t kDefaultJpegQuality = 90;

    /**
     * Decodes encoded image bytes (JPEG/PNG/BMP/GIF) into tightly packed RGBA_8888.
     * When maxDim > 0 and either dimension exceeds maxDim, downsamples preserving aspect ratio.
     */
    [[nodiscard]] static bool decodeMemory(
        const uint8_t* data,
        size_t size,
        int32_t maxDim,
        NokiaDecodedImage& out,
        std::string* outError = nullptr
    );

    /**
     * Reads and decodes an image file from disk into tightly packed RGBA_8888.
     * When maxDim > 0 and either dimension exceeds maxDim, downsamples preserving aspect ratio.
     */
    [[nodiscard]] static bool decodeFile(
        const std::string& path,
        int32_t maxDim,
        NokiaDecodedImage& out,
        std::string* outError = nullptr
    );

    /**
     * Downsamples an RGBA_8888 buffer using area-weighted box averaging so the longest side
     * is at most maxDim pixels. Returns false if input arguments are invalid.
     */
    [[nodiscard]] static bool downsampleRgba(
        const uint32_t* srcRgba,
        int32_t srcStridePx,
        int32_t srcW,
        int32_t srcH,
        int32_t maxDim,
        NokiaDecodedImage& out
    );

    /**
     * Encodes an RGBA_8888 buffer into JPEG bytes (quality clamped to 1..100).
     */
    [[nodiscard]] static bool encodeJpegToMemory(
        const uint32_t* rgbaPixels,
        int32_t stridePx,
        int32_t width,
        int32_t height,
        int32_t quality,
        std::vector<uint8_t>& outJpeg,
        std::string* outError = nullptr
    );

    /**
     * Encodes an RGBA_8888 buffer into lossless PNG bytes.
     */
    [[nodiscard]] static bool encodePngToMemory(
        const uint32_t* rgbaPixels,
        int32_t stridePx,
        int32_t width,
        int32_t height,
        std::vector<uint8_t>& outPng,
        std::string* outError = nullptr
    );

    /**
     * Encodes an RGBA_8888 buffer to JPEG and writes it atomically to disk via a temp file.
     */
    [[nodiscard]] static bool saveJpegToFile(
        const std::string& path,
        const uint32_t* rgbaPixels,
        int32_t stridePx,
        int32_t width,
        int32_t height,
        int32_t quality = kDefaultJpegQuality,
        std::string* outError = nullptr
    );

    [[nodiscard]] static bool inflateRawDeflate(
        const uint8_t* src,
        size_t srcLen,
        std::vector<uint8_t>& outBytes
    );
};

} // namespace nokia

#endif // NOKIA_IMAGE_CODEC_HPP
