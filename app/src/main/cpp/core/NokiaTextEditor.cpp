#include "NokiaTextEditor.hpp"

#include <algorithm>

namespace nokia {

uint32_t NokiaTextEditor::decodeCodePoint(std::string_view s, size_t pos, size_t& outLen) {
    if (pos >= s.size()) {
        outLen = 0;
        return 0;
    }
    const unsigned char b0 = static_cast<unsigned char>(s[pos]);
    if (b0 < 0x80u) {
        outLen = 1;
        return b0;
    }
    if ((b0 & 0xE0u) == 0xC0u && pos + 1 < s.size()) {
        outLen = 2;
        return ((b0 & 0x1Fu) << 6) | (static_cast<unsigned char>(s[pos + 1]) & 0x3Fu);
    }
    if ((b0 & 0xF0u) == 0xE0u && pos + 2 < s.size()) {
        outLen = 3;
        return ((b0 & 0x0Fu) << 12) |
               ((static_cast<unsigned char>(s[pos + 1]) & 0x3Fu) << 6) |
               (static_cast<unsigned char>(s[pos + 2]) & 0x3Fu);
    }
    if ((b0 & 0xF8u) == 0xF0u && pos + 3 < s.size()) {
        outLen = 4;
        return ((b0 & 0x07u) << 18) |
               ((static_cast<unsigned char>(s[pos + 1]) & 0x3Fu) << 12) |
               ((static_cast<unsigned char>(s[pos + 2]) & 0x3Fu) << 6) |
               (static_cast<unsigned char>(s[pos + 3]) & 0x3Fu);
    }
    outLen = 1;
    return 0xFFFDu;
}

bool NokiaTextEditor::isCombiningOrExtend(uint32_t cp) {
    // Unicode combining diacritical marks
    if ((cp >= 0x0300u && cp <= 0x036Fu) ||
        (cp >= 0x1AB0u && cp <= 0x1AFFu) ||
        (cp >= 0x1DC0u && cp <= 0x1DFFu) ||
        (cp >= 0x20D0u && cp <= 0x20FFu) ||
        (cp >= 0xFE20u && cp <= 0xFE2Fu)) {
        return true;
    }
    // Devanagari & Indic combining marks (matras, virama/halant, nukta, chandrabindu, anusvara, visarga)
    if ((cp >= 0x0900u && cp <= 0x0903u) ||
        (cp >= 0x093Au && cp <= 0x094Fu) ||
        (cp >= 0x0951u && cp <= 0x0957u) ||
        (cp >= 0x0962u && cp <= 0x0963u)) {
        return true;
    }
    // Variation selectors & emoji skin-tone modifiers
    if ((cp >= 0xFE00u && cp <= 0xFE0Fu) ||
        (cp >= 0xE0100u && cp <= 0xE01EFu) ||
        (cp >= 0x1F3FBu && cp <= 0x1F3FFu)) {
        return true;
    }
    return false;
}

bool NokiaTextEditor::isWordCodePoint(uint32_t cp) {
    if ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z') ||
        (cp >= '0' && cp <= '9') || cp == '_') {
        return true;
    }
    // Devanagari and general non-ASCII letters/marks
    if (cp >= 0x0900u && cp <= 0x097Fu) return true;
    if (cp >= 0x00C0u && cp <= 0x024Fu) return true;
    return false;
}

std::vector<size_t> NokiaTextEditor::graphemeBoundaries(std::string_view utf8) {
    std::vector<size_t> bounds;
    bounds.push_back(0);
    if (utf8.empty()) return bounds;

    size_t pos = 0;
    uint32_t prevCp = 0;
    bool prevWasZwj = false;
    bool prevWasVirama = false;

    while (pos < utf8.size()) {
        size_t len = 0;
        const uint32_t cp = decodeCodePoint(utf8, pos, len);
        if (len == 0) break;

        if (pos > 0) {
            const bool isRegionalPair = (prevCp >= 0x1F1E6u && prevCp <= 0x1F1FFu) &&
                                        (cp >= 0x1F1E6u && cp <= 0x1F1FFu);
            const bool keepTogether =
                (cp == 0x200Du) ||           // ZWJ joins forward & backward
                prevWasZwj ||                // char after ZWJ stays in emoji/conjunct cluster
                isCombiningOrExtend(cp) ||   // matras, accents, VS16, skin tone
                prevWasVirama ||             // Devanagari halant keeps conjunct cluster intact
                (cp == 0x0Du) ||
                (prevCp == 0x0Du && cp == 0x0Au) ||
                isRegionalPair;

            if (!keepTogether) {
                bounds.push_back(pos);
            }
        }
        prevWasZwj = (cp == 0x200Du);
        prevWasVirama = (cp == 0x094Du);
        prevCp = cp;
        pos += len;
    }

    if (bounds.back() != utf8.size()) {
        bounds.push_back(utf8.size());
    }
    return bounds;
}

NokiaTextEditor::NokiaTextEditor(std::string initialText, size_t maxUndoEntries)
    : text_(std::move(initialText)),
      caret_(text_.size()),
      anchor_(text_.size()),
      maxUndoEntries_(std::max<size_t>(4u, maxUndoEntries)) {}

void NokiaTextEditor::setText(std::string text, bool recordUndo) {
    if (recordUndo) pushUndo();
    text_ = std::move(text);
    caret_ = text_.size();
    anchor_ = text_.size();
    selecting_ = false;
    hasPreferredCol_ = false;
}

std::string NokiaTextEditor::selectedText() const {
    if (!hasSelection()) return {};
    return text_.substr(selectionStart(), selectionEnd() - selectionStart());
}

void NokiaTextEditor::setSelectionMode(bool enabled) {
    selecting_ = enabled;
    if (!enabled && anchor_ == caret_) {
        anchor_ = caret_;
    }
}

void NokiaTextEditor::toggleSelectionMode() {
    if (selecting_ || hasSelection()) {
        clearSelection();
    } else {
        anchor_ = caret_;
        selecting_ = true;
    }
}

void NokiaTextEditor::clearSelection() {
    anchor_ = caret_;
    selecting_ = false;
}

void NokiaTextEditor::pushUndo() {
    if (undoStack_.size() >= maxUndoEntries_) {
        undoStack_.erase(undoStack_.begin());
    }
    undoStack_.push_back(TextSnapshot{text_, caret_, anchor_, selecting_});
    redoStack_.clear();
}

size_t NokiaTextEditor::prevGrapheme(size_t bytePos) const {
    const auto bounds = graphemeBoundaries(text_);
    size_t prev = 0;
    for (size_t b : bounds) {
        if (b >= bytePos) return prev;
        prev = b;
    }
    return prev;
}

size_t NokiaTextEditor::nextGrapheme(size_t bytePos) const {
    const auto bounds = graphemeBoundaries(text_);
    for (size_t b : bounds) {
        if (b > bytePos) return b;
    }
    return text_.size();
}

size_t NokiaTextEditor::lineStartOf(size_t bytePos) const {
    const size_t clamped = std::min(bytePos, text_.size());
    const size_t nl = text_.rfind('\n', clamped == 0 ? 0 : clamped - 1);
    if (clamped == 0 || nl == std::string::npos) return 0;
    return nl + 1;
}

size_t NokiaTextEditor::lineEndOf(size_t bytePos) const {
    const size_t clamped = std::min(bytePos, text_.size());
    const size_t nl = text_.find('\n', clamped);
    return (nl == std::string::npos) ? text_.size() : nl;
}

size_t NokiaTextEditor::graphemeColumnOf(size_t bytePos) const {
    const size_t start = lineStartOf(bytePos);
    const std::string_view slice(text_.data() + start, std::min(bytePos, text_.size()) - start);
    const auto bounds = graphemeBoundaries(slice);
    return bounds.empty() ? 0 : bounds.size() - 1;
}

size_t NokiaTextEditor::byteAtGraphemeColumn(size_t lineStart, size_t lineEnd, size_t targetCol) const {
    const std::string_view slice(text_.data() + lineStart, lineEnd - lineStart);
    const auto bounds = graphemeBoundaries(slice);
    if (bounds.empty()) return lineStart;
    const size_t idx = std::min(targetCol, bounds.size() - 1);
    return lineStart + bounds[idx];
}

void NokiaTextEditor::applyCursor(size_t nextCaret, bool extend) {
    caret_ = std::min(nextCaret, text_.size());
    if (!extend && !selecting_) {
        anchor_ = caret_;
    }
}

void NokiaTextEditor::moveLeft(bool extend) {
    hasPreferredCol_ = false;
    if (!extend && !selecting_ && hasSelection()) {
        const size_t s = selectionStart();
        caret_ = s;
        anchor_ = s;
        return;
    }
    applyCursor(prevGrapheme(caret_), extend);
}

void NokiaTextEditor::moveRight(bool extend) {
    hasPreferredCol_ = false;
    if (!extend && !selecting_ && hasSelection()) {
        const size_t e = selectionEnd();
        caret_ = e;
        anchor_ = e;
        return;
    }
    applyCursor(nextGrapheme(caret_), extend);
}

void NokiaTextEditor::moveWordLeft(bool extend) {
    hasPreferredCol_ = false;
    size_t pos = caret_;
    while (pos > 0) {
        const size_t prev = prevGrapheme(pos);
        size_t len = 0;
        const uint32_t cp = decodeCodePoint(text_, prev, len);
        if (isWordCodePoint(cp)) break;
        pos = prev;
    }
    while (pos > 0) {
        const size_t prev = prevGrapheme(pos);
        size_t len = 0;
        const uint32_t cp = decodeCodePoint(text_, prev, len);
        if (!isWordCodePoint(cp)) break;
        pos = prev;
    }
    applyCursor(pos, extend);
}

void NokiaTextEditor::moveWordRight(bool extend) {
    hasPreferredCol_ = false;
    size_t pos = caret_;
    while (pos < text_.size()) {
        size_t len = 0;
        const uint32_t cp = decodeCodePoint(text_, pos, len);
        if (!isWordCodePoint(cp)) break;
        pos = nextGrapheme(pos);
    }
    while (pos < text_.size()) {
        size_t len = 0;
        const uint32_t cp = decodeCodePoint(text_, pos, len);
        if (isWordCodePoint(cp)) break;
        pos = nextGrapheme(pos);
    }
    applyCursor(pos, extend);
}

void NokiaTextEditor::moveUp(bool extend) {
    const size_t curStart = lineStartOf(caret_);
    if (!hasPreferredCol_) {
        preferredCol_ = graphemeColumnOf(caret_);
        hasPreferredCol_ = true;
    }
    if (curStart == 0) {
        applyCursor(0, extend);
        return;
    }
    const size_t prevEnd = curStart - 1;
    const size_t prevStart = lineStartOf(prevEnd);
    applyCursor(byteAtGraphemeColumn(prevStart, prevEnd, preferredCol_), extend);
}

void NokiaTextEditor::moveDown(bool extend) {
    const size_t curEnd = lineEndOf(caret_);
    if (!hasPreferredCol_) {
        preferredCol_ = graphemeColumnOf(caret_);
        hasPreferredCol_ = true;
    }
    if (curEnd >= text_.size()) {
        applyCursor(text_.size(), extend);
        return;
    }
    const size_t nextStart = curEnd + 1;
    const size_t nextEnd = lineEndOf(nextStart);
    applyCursor(byteAtGraphemeColumn(nextStart, nextEnd, preferredCol_), extend);
}

void NokiaTextEditor::moveHome(bool extend) {
    hasPreferredCol_ = false;
    applyCursor(lineStartOf(caret_), extend);
}

void NokiaTextEditor::moveEnd(bool extend) {
    hasPreferredCol_ = false;
    applyCursor(lineEndOf(caret_), extend);
}

void NokiaTextEditor::selectWordAtCaret() {
    hasPreferredCol_ = false;
    size_t start = caret_;
    size_t end = caret_;
    while (start > 0) {
        const size_t prev = prevGrapheme(start);
        size_t len = 0;
        if (!isWordCodePoint(decodeCodePoint(text_, prev, len))) break;
        start = prev;
    }
    while (end < text_.size()) {
        size_t len = 0;
        if (!isWordCodePoint(decodeCodePoint(text_, end, len))) break;
        end = nextGrapheme(end);
    }
    anchor_ = start;
    caret_ = end;
    selecting_ = (anchor_ != caret_);
}

void NokiaTextEditor::selectLineAtCaret() {
    hasPreferredCol_ = false;
    anchor_ = lineStartOf(caret_);
    caret_ = lineEndOf(caret_);
    selecting_ = (anchor_ != caret_);
}

void NokiaTextEditor::selectAll() {
    hasPreferredCol_ = false;
    anchor_ = 0;
    caret_ = text_.size();
    selecting_ = !text_.empty();
}

void NokiaTextEditor::replaceRange(size_t start, size_t end, std::string_view replacement, bool recordUndo) {
    const size_t s = std::min(start, text_.size());
    const size_t e = std::min(std::max(end, s), text_.size());
    if (recordUndo) pushUndo();
    text_.replace(s, e - s, replacement.data(), replacement.size());
    caret_ = s + replacement.size();
    anchor_ = caret_;
    selecting_ = false;
    hasPreferredCol_ = false;
}

void NokiaTextEditor::insertText(std::string_view input) {
    if (input.empty()) return;
    replaceRange(selectionStart(), selectionEnd(), input, true);
}

bool NokiaTextEditor::backspace() {
    if (hasSelection()) {
        return deleteSelection();
    }
    if (caret_ == 0) return false;
    const size_t prev = prevGrapheme(caret_);
    replaceRange(prev, caret_, "", true);
    return true;
}

bool NokiaTextEditor::deleteForward() {
    if (hasSelection()) {
        return deleteSelection();
    }
    if (caret_ >= text_.size()) return false;
    const size_t next = nextGrapheme(caret_);
    replaceRange(caret_, next, "", true);
    return true;
}

bool NokiaTextEditor::deleteSelection() {
    if (!hasSelection()) return false;
    replaceRange(selectionStart(), selectionEnd(), "", true);
    return true;
}

ClipboardResult NokiaTextEditor::copy(NokiaClipboard& clipboard, bool isSensitive) const {
    if (!hasSelection()) {
        ClipboardResult empty;
        empty.status = NokiaServiceStatus::NOKIA_SVC_EMPTY;
        empty.errorMessage = "No text selected";
        return empty;
    }
    return clipboard.copySelected(selectedText(), isSensitive);
}

ClipboardResult NokiaTextEditor::cut(NokiaClipboard& clipboard, bool isSensitive) {
    if (!hasSelection()) {
        ClipboardResult empty;
        empty.status = NokiaServiceStatus::NOKIA_SVC_EMPTY;
        empty.errorMessage = "No text selected";
        return empty;
    }
    const ClipboardResult res = clipboard.cutText(selectedText(), isSensitive);
    if (res.ok()) {
        deleteSelection();
    }
    return res;
}

ClipboardResult NokiaTextEditor::paste(NokiaClipboard& clipboard) {
    const ClipboardResult res = clipboard.pasteText();
    if (res.ok() && !res.text.empty()) {
        insertText(res.text);
    }
    return res;
}

bool NokiaTextEditor::undo() {
    if (undoStack_.empty()) return false;
    redoStack_.push_back(TextSnapshot{text_, caret_, anchor_, selecting_});
    const TextSnapshot snap = std::move(undoStack_.back());
    undoStack_.pop_back();
    text_ = snap.text;
    caret_ = std::min(snap.caretByte, text_.size());
    anchor_ = std::min(snap.anchorByte, text_.size());
    selecting_ = snap.selecting;
    hasPreferredCol_ = false;
    return true;
}

bool NokiaTextEditor::redo() {
    if (redoStack_.empty()) return false;
    undoStack_.push_back(TextSnapshot{text_, caret_, anchor_, selecting_});
    const TextSnapshot snap = std::move(redoStack_.back());
    redoStack_.pop_back();
    text_ = snap.text;
    caret_ = std::min(snap.caretByte, text_.size());
    anchor_ = std::min(snap.anchorByte, text_.size());
    selecting_ = snap.selecting;
    hasPreferredCol_ = false;
    return true;
}

} // namespace nokia
