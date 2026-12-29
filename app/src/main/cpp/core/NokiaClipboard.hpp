#ifndef NOKIA_CLIPBOARD_HPP
#define NOKIA_CLIPBOARD_HPP

#include <cstddef>
#include <cstdint>
#include <mutex>
#include <string>
#include <string_view>
#include "../hal/nokia_platform_services.h"

namespace nokia {

struct ClipboardResult {
    NokiaServiceStatus status = NokiaServiceStatus::NOKIA_SVC_OK;
    std::string text;
    bool isSensitive = false;
    std::string errorMessage;

    [[nodiscard]] bool ok() const noexcept {
        return status == NokiaServiceStatus::NOKIA_SVC_OK;
    }
};

/**
 * Universal platform-independent clipboard controller.
 * - UTF-8, multilingual (Hindi/English/etc.), emoji, and large text up to maxBytes.
 * - Avoids redundant writes when content & sensitivity match the last committed snapshot.
 * - Tracks a monotonic generation counter to avoid unnecessary backend reads.
 * - Never reports failure as success; validates URLs before copyUrl().
 * - Works with an injected NokiaClipboardOps backend (Android/Linux/custom BSP)
 *   or falls back to an internal in-memory UTF-8 buffer when no backend is bound.
 */
class NokiaClipboard {
public:
    explicit NokiaClipboard(size_t maxBytes = NOKIA_CLIPBOARD_MAX_BYTES);

    void setProvider(const NokiaClipboardOps* ops);

    ClipboardResult copyText(std::string_view text, bool isSensitive = false);
    ClipboardResult cutText(std::string_view selectedText, bool isSensitive = false);
    ClipboardResult copySelected(std::string_view selectedText, bool isSensitive = false);
    ClipboardResult copyUrl(std::string_view url);
    ClipboardResult readText();
    ClipboardResult pasteText();
    bool hasText() const;
    ClipboardResult clear();

    [[nodiscard]] uint64_t generation() const noexcept;
    [[nodiscard]] size_t maxBytes() const noexcept { return maxBytes_; }

    static bool isSafeShareOrCopyUrl(std::string_view url);

private:
    size_t maxBytes_;
    mutable std::mutex mutex_;
    const NokiaClipboardOps* provider_ = nullptr;
    std::string localBuffer_;
    bool localSensitive_ = false;
    bool hasLocalCache_ = false;
    uint64_t generation_ = 0;
};

} // namespace nokia

#endif // NOKIA_CLIPBOARD_HPP
