#ifndef NOKIA_TEXT_EDITOR_HPP
#define NOKIA_TEXT_EDITOR_HPP

#include <cstddef>
#include <string>
#include <string_view>
#include <vector>
#include "NokiaClipboard.hpp"

namespace nokia {

struct TextSnapshot {
    std::string text;
    size_t caretByte = 0;
    size_t anchorByte = 0;
    bool selecting = false;
};

/**
 * Portable C++20 text editing & selection controller.
 * - UTF-8 code-point & grapheme-cluster-safe boundaries (Devanagari combining marks,
 *   variation selectors, skin tone modifiers, ZWJ emoji sequences).
 * - Selection supports extend, shrink, reverse, word selection, line selection, Select All.
 * - Multiline Up/Down movement preserves preferred horizontal grapheme column.
 * - Bounded Undo/Redo stack with clean selection & caret restoration.
 */
class NokiaTextEditor {
public:
    explicit NokiaTextEditor(std::string initialText = "", size_t maxUndoEntries = 64u);

    void setText(std::string text, bool recordUndo = false);
    [[nodiscard]] const std::string& text() const noexcept { return text_; }
    [[nodiscard]] size_t caret() const noexcept { return caret_; }
    [[nodiscard]] size_t anchor() const noexcept { return anchor_; }
    [[nodiscard]] bool isSelectionMode() const noexcept { return selecting_; }
    [[nodiscard]] bool hasSelection() const noexcept { return anchor_ != caret_; }
    [[nodiscard]] size_t selectionStart() const noexcept { return anchor_ < caret_ ? anchor_ : caret_; }
    [[nodiscard]] size_t selectionEnd() const noexcept { return anchor_ > caret_ ? anchor_ : caret_; }
    [[nodiscard]] std::string selectedText() const;

    void setSelectionMode(bool enabled);
    void toggleSelectionMode();
    void clearSelection();

    // Caret & selection navigation
    void moveLeft(bool extend = false);
    void moveRight(bool extend = false);
    void moveWordLeft(bool extend = false);
    void moveWordRight(bool extend = false);
    void moveUp(bool extend = false);
    void moveDown(bool extend = false);
    void moveHome(bool extend = false);
    void moveEnd(bool extend = false);
    void selectWordAtCaret();
    void selectLineAtCaret();
    void selectAll();

    // Editing operations
    void insertText(std::string_view input);
    bool backspace();
    bool deleteForward();
    bool deleteSelection();

    // Clipboard integration
    ClipboardResult copy(NokiaClipboard& clipboard, bool isSensitive = false) const;
    ClipboardResult cut(NokiaClipboard& clipboard, bool isSensitive = false);
    ClipboardResult paste(NokiaClipboard& clipboard);

    // Undo / Redo
    [[nodiscard]] bool canUndo() const noexcept { return !undoStack_.empty(); }
    [[nodiscard]] bool canRedo() const noexcept { return !redoStack_.empty(); }
    bool undo();
    bool redo();

    // Grapheme utility exposed for tests and external callers
    static std::vector<size_t> graphemeBoundaries(std::string_view utf8);

private:
    void pushUndo();
    void applyCursor(size_t nextCaret, bool extend);
    void replaceRange(size_t start, size_t end, std::string_view replacement, bool recordUndo = true);
    [[nodiscard]] size_t prevGrapheme(size_t bytePos) const;
    [[nodiscard]] size_t nextGrapheme(size_t bytePos) const;
    [[nodiscard]] size_t lineStartOf(size_t bytePos) const;
    [[nodiscard]] size_t lineEndOf(size_t bytePos) const;
    [[nodiscard]] size_t graphemeColumnOf(size_t bytePos) const;
    [[nodiscard]] size_t byteAtGraphemeColumn(size_t lineStart, size_t lineEnd, size_t targetCol) const;
    [[nodiscard]] static uint32_t decodeCodePoint(std::string_view s, size_t pos, size_t& outLen);
    [[nodiscard]] static bool isCombiningOrExtend(uint32_t cp);
    [[nodiscard]] static bool isWordCodePoint(uint32_t cp);

    std::string text_;
    size_t caret_ = 0;
    size_t anchor_ = 0;
    bool selecting_ = false;
    bool hasPreferredCol_ = false;
    size_t preferredCol_ = 0;
    size_t maxUndoEntries_;
    std::vector<TextSnapshot> undoStack_;
    std::vector<TextSnapshot> redoStack_;
};

} // namespace nokia

#endif // NOKIA_TEXT_EDITOR_HPP
