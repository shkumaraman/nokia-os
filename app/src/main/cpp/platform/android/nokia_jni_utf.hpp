#ifndef NOKIA_JNI_UTF_HPP
#define NOKIA_JNI_UTF_HPP

#include <jni.h>
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace nokia::jni {

inline void appendUtf8CodePoint(std::string& out, uint32_t cp) {
    if (cp <= 0x7Fu) {
        out.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7FFu) {
        out.push_back(static_cast<char>(0xC0u | (cp >> 6)));
        out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
    } else if (cp <= 0xFFFFu) {
        out.push_back(static_cast<char>(0xE0u | (cp >> 12)));
        out.push_back(static_cast<char>(0x80u | ((cp >> 6) & 0x3Fu)));
        out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
    } else if (cp <= 0x10FFFFu) {
        out.push_back(static_cast<char>(0xF0u | (cp >> 18)));
        out.push_back(static_cast<char>(0x80u | ((cp >> 12) & 0x3Fu)));
        out.push_back(static_cast<char>(0x80u | ((cp >> 6) & 0x3Fu)));
        out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
    } else {
        appendUtf8CodePoint(out, 0xFFFDu);
    }
}

/**
 * Converts a Java UTF-16 jstring into standard UTF-8 (preserving 4-byte supplementary
 * emoji/Unicode sequences cleanly without JNI Modified-UTF-8/CESU-8 surrogate splitting).
 */
inline std::string fromJString(JNIEnv* env, jstring value) {
    if (!env || !value) return {};
    const jsize len = env->GetStringLength(value);
    if (len <= 0) return {};
    const jchar* chars = env->GetStringChars(value, nullptr);
    if (!chars) return {};

    std::string out;
    out.reserve(static_cast<size_t>(len));
    for (jsize i = 0; i < len; ++i) {
        uint32_t cp = static_cast<uint32_t>(chars[i]);
        if (cp >= 0xD800u && cp <= 0xDBFFu) {
            if (i + 1 < len) {
                const uint32_t lo = static_cast<uint32_t>(chars[i + 1]);
                if (lo >= 0xDC00u && lo <= 0xDFFFu) {
                    cp = 0x10000u + (((cp - 0xD800u) << 10) | (lo - 0xDC00u));
                    ++i;
                } else {
                    cp = 0xFFFDu;
                }
            } else {
                cp = 0xFFFDu;
            }
        } else if (cp >= 0xDC00u && cp <= 0xDFFFu) {
            cp = 0xFFFDu;
        }
        appendUtf8CodePoint(out, cp);
    }

    env->ReleaseStringChars(value, chars);
    return out;
}

/**
 * Converts standard UTF-8 (including 4-byte supplementary emoji/Unicode) into a Java jstring
 * via UTF-16 NewString, avoiding ART JNI NewStringUTF Modified-UTF-8 rejection crashes.
 */
inline jstring toJString(JNIEnv* env, std::string_view utf8) {
    if (!env) return nullptr;
    if (utf8.empty()) {
        const jchar empty = 0;
        return env->NewString(&empty, 0);
    }

    std::vector<jchar> utf16;
    utf16.reserve(utf8.size());
    size_t i = 0;
    while (i < utf8.size()) {
        const unsigned char b0 = static_cast<unsigned char>(utf8[i]);
        uint32_t cp = 0xFFFDu;
        if (b0 < 0x80u) {
            cp = b0;
            i += 1;
        } else if ((b0 & 0xE0u) == 0xC0u && i + 1 < utf8.size()) {
            const unsigned char b1 = static_cast<unsigned char>(utf8[i + 1]);
            if ((b1 & 0xC0u) == 0x80u) {
                const uint32_t decoded = ((b0 & 0x1Fu) << 6) | (b1 & 0x3Fu);
                if (decoded >= 0x80u) cp = decoded;
                i += 2;
            } else {
                i += 1;
            }
        } else if ((b0 & 0xF0u) == 0xE0u && i + 2 < utf8.size()) {
            const unsigned char b1 = static_cast<unsigned char>(utf8[i + 1]);
            const unsigned char b2 = static_cast<unsigned char>(utf8[i + 2]);
            if ((b1 & 0xC0u) == 0x80u && (b2 & 0xC0u) == 0x80u) {
                const uint32_t decoded = ((b0 & 0x0Fu) << 12) |
                                         ((b1 & 0x3Fu) << 6) |
                                         (b2 & 0x3Fu);
                if (decoded >= 0x800u && !(decoded >= 0xD800u && decoded <= 0xDFFFu)) {
                    cp = decoded;
                }
                i += 3;
            } else {
                i += 1;
            }
        } else if ((b0 & 0xF8u) == 0xF0u && i + 3 < utf8.size()) {
            const unsigned char b1 = static_cast<unsigned char>(utf8[i + 1]);
            const unsigned char b2 = static_cast<unsigned char>(utf8[i + 2]);
            const unsigned char b3 = static_cast<unsigned char>(utf8[i + 3]);
            if ((b1 & 0xC0u) == 0x80u && (b2 & 0xC0u) == 0x80u && (b3 & 0xC0u) == 0x80u) {
                const uint32_t decoded = ((b0 & 0x07u) << 18) |
                                         ((b1 & 0x3Fu) << 12) |
                                         ((b2 & 0x3Fu) << 6) |
                                         (b3 & 0x3Fu);
                if (decoded >= 0x10000u && decoded <= 0x10FFFFu) {
                    cp = decoded;
                }
                i += 4;
            } else {
                i += 1;
            }
        } else {
            i += 1;
        }

        if (cp <= 0xFFFFu) {
            utf16.push_back(static_cast<jchar>(cp));
        } else {
            const uint32_t adj = cp - 0x10000u;
            utf16.push_back(static_cast<jchar>(0xD800u + (adj >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00u + (adj & 0x3FFu)));
        }
    }

    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

} // namespace nokia::jni

#endif // NOKIA_JNI_UTF_HPP
