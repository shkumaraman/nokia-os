#include "NokiaClipboard.hpp"

#include <algorithm>
#include <cctype>
#include <vector>

namespace nokia {

namespace {
std::string toLowerAscii(std::string_view input) {
    std::string out;
    out.reserve(input.size());
    for (unsigned char c : input) {
        out.push_back(static_cast<char>(std::tolower(c)));
    }
    return out;
}

std::string_view trimAscii(std::string_view s) {
    while (!s.empty() && std::isspace(static_cast<unsigned char>(s.front()))) {
        s.remove_prefix(1);
    }
    while (!s.empty() && std::isspace(static_cast<unsigned char>(s.back()))) {
        s.remove_suffix(1);
    }
    return s;
}
} // namespace

NokiaClipboard::NokiaClipboard(size_t maxBytes)
    : maxBytes_(std::max<size_t>(1024u, maxBytes)) {}

void NokiaClipboard::setProvider(const NokiaClipboardOps* ops) {
    std::lock_guard<std::mutex> lock(mutex_);
    provider_ = ops;
    hasLocalCache_ = false;
    generation_++;
}

bool NokiaClipboard::isSafeShareOrCopyUrl(std::string_view url) {
    const std::string_view trimmed = trimAscii(url);
    if (trimmed.empty()) return false;
    const std::string lower = toLowerAscii(trimmed);
    if (lower.rfind("javascript:", 0) == 0 ||
        lower.rfind("data:", 0) == 0 ||
        lower.rfind("vbscript:", 0) == 0 ||
        lower.rfind("file:", 0) == 0 ||
        lower.rfind("content:", 0) == 0) {
        return false;
    }
    return lower.rfind("https://", 0) == 0 ||
           lower.rfind("http://", 0) == 0 ||
           lower.rfind("mailto:", 0) == 0 ||
           lower.rfind("tel:", 0) == 0;
}

ClipboardResult NokiaClipboard::copyText(std::string_view text, bool isSensitive) {
    ClipboardResult result;
    if (text.empty()) {
        result.status = NokiaServiceStatus::NOKIA_SVC_EMPTY;
        result.errorMessage = "Nothing to copy";
        return result;
    }
    if (text.size() > maxBytes_) {
        result.status = NokiaServiceStatus::NOKIA_SVC_TOO_LARGE;
        result.errorMessage = "Text exceeds clipboard size limit";
        return result;
    }

    std::lock_guard<std::mutex> lock(mutex_);
    // Avoid redundant writes when identical content and sensitivity are already committed.
    if (hasLocalCache_ && localSensitive_ == isSensitive && localBuffer_ == text) {
        result.status = NokiaServiceStatus::NOKIA_SVC_OK;
        result.text = localBuffer_;
        result.isSensitive = localSensitive_;
        return result;
    }

    if (provider_ != nullptr && provider_->write_text != nullptr) {
        const NokiaServiceStatus st = provider_->write_text(
            provider_->user_data,
            text.data(),
            text.size(),
            isSensitive
        );
        if (st != NokiaServiceStatus::NOKIA_SVC_OK) {
            result.status = st;
            result.errorMessage = "Platform clipboard rejected write";
            return result;
        }
    }

    localBuffer_.assign(text.data(), text.size());
    localSensitive_ = isSensitive;
    hasLocalCache_ = true;
    generation_++;

    result.status = NokiaServiceStatus::NOKIA_SVC_OK;
    result.text = localBuffer_;
    result.isSensitive = localSensitive_;
    return result;
}

ClipboardResult NokiaClipboard::cutText(std::string_view selectedText, bool isSensitive) {
    return copyText(selectedText, isSensitive);
}

ClipboardResult NokiaClipboard::copySelected(std::string_view selectedText, bool isSensitive) {
    return copyText(selectedText, isSensitive);
}

ClipboardResult NokiaClipboard::copyUrl(std::string_view url) {
    const std::string_view trimmed = trimAscii(url);
    if (!isSafeShareOrCopyUrl(trimmed)) {
        ClipboardResult result;
        result.status = NokiaServiceStatus::NOKIA_SVC_INVALID_ARG;
        result.errorMessage = "Unsupported or unsafe URL scheme";
        return result;
    }
    return copyText(trimmed, false);
}

ClipboardResult NokiaClipboard::readText() {
    std::lock_guard<std::mutex> lock(mutex_);
    ClipboardResult result;

    if (provider_ != nullptr && provider_->read_text != nullptr) {
        std::vector<char> buf(std::min<size_t>(maxBytes_, 65536u) + 1u, '\0');
        size_t outLen = 0;
        bool outSensitive = false;
        NokiaServiceStatus st = provider_->read_text(
            provider_->user_data,
            buf.data(),
            buf.size() - 1u,
            &outLen,
            &outSensitive
        );
        if (st == NokiaServiceStatus::NOKIA_SVC_TOO_LARGE && outLen > buf.size() - 1u && outLen <= maxBytes_) {
            buf.resize(outLen + 1u, '\0');
            st = provider_->read_text(
                provider_->user_data,
                buf.data(),
                buf.size() - 1u,
                &outLen,
                &outSensitive
            );
        }
        if (st != NokiaServiceStatus::NOKIA_SVC_OK) {
            if (st == NokiaServiceStatus::NOKIA_SVC_EMPTY) {
                localBuffer_.clear();
                localSensitive_ = false;
                hasLocalCache_ = true;
            }
            result.status = st;
            result.errorMessage = (st == NokiaServiceStatus::NOKIA_SVC_EMPTY)
                ? "Clipboard is empty"
                : "Platform clipboard read failed";
            return result;
        }
        localBuffer_.assign(buf.data(), outLen);
        localSensitive_ = outSensitive;
        hasLocalCache_ = true;
        result.status = NokiaServiceStatus::NOKIA_SVC_OK;
        result.text = localBuffer_;
        result.isSensitive = outSensitive;
        return result;
    }

    if (localBuffer_.empty()) {
        result.status = NokiaServiceStatus::NOKIA_SVC_EMPTY;
        result.errorMessage = "Clipboard is empty";
        return result;
    }
    result.status = NokiaServiceStatus::NOKIA_SVC_OK;
    result.text = localBuffer_;
    result.isSensitive = localSensitive_;
    return result;
}

ClipboardResult NokiaClipboard::pasteText() {
    return readText();
}

bool NokiaClipboard::hasText() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (provider_ != nullptr && provider_->has_text != nullptr) {
        return provider_->has_text(provider_->user_data);
    }
    return !localBuffer_.empty();
}

ClipboardResult NokiaClipboard::clear() {
    std::lock_guard<std::mutex> lock(mutex_);
    ClipboardResult result;
    if (provider_ != nullptr && provider_->clear != nullptr) {
        const NokiaServiceStatus st = provider_->clear(provider_->user_data);
        if (st != NokiaServiceStatus::NOKIA_SVC_OK) {
            result.status = st;
            result.errorMessage = "Platform clipboard clear failed";
            return result;
        }
    }
    localBuffer_.clear();
    localSensitive_ = false;
    hasLocalCache_ = true;
    generation_++;
    result.status = NokiaServiceStatus::NOKIA_SVC_OK;
    return result;
}

uint64_t NokiaClipboard::generation() const noexcept {
    std::lock_guard<std::mutex> lock(mutex_);
    return generation_;
}

} // namespace nokia
