package com.example.texteditor

import com.example.platform.ClipboardResult
import com.example.platform.ClipboardStatus
import com.example.platform.NokiaClipboard
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Immutable snapshot of an active text editing session.
 * All indices are UTF-16 code-unit offsets aligned strictly to Unicode
 * grapheme cluster boundaries (never splitting emoji ZWJ sequences, combining
 * marks, or Hindi Devanagari conjuncts/matras).
 */
data class TextEditorState(
    val text: String = "",
    val caret: Int = 0,
    val anchor: Int = 0,
    val isSelectionMode: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val composingStart: Int = -1,
    val composingEnd: Int = -1
) {
    val hasSelection: Boolean get() = anchor != caret
    val selectionStart: Int get() = min(anchor, caret)
    val selectionEnd: Int get() = max(anchor, caret)
    val selectedText: String
        get() = if (hasSelection) {
            text.substring(selectionStart.coerceIn(0, text.length), selectionEnd.coerceIn(0, text.length))
        } else {
            ""
        }
}

enum class TextEditorOptionId {
    SELECT,
    SELECT_ALL,
    COPY,
    CUT,
    PASTE,
    DELETE,
    UNDO,
    REDO,
    SHARE,
    OPEN_LINK,
    COPY_LINK,
    SHARE_LINK,
    COPY_PAGE_URL,
    COPY_SELECTED_TEXT,
    SHARE_SELECTED_TEXT,
    TOGGLE_POINTER_MODE
}

data class TextEditorOptionItem(
    val id: TextEditorOptionId,
    val label: String,
    val enabled: Boolean = true
)

/**
 * Universal Nokia OS contextual Options builder for text fields.
 * Strictly obeys Phase 4 visibility rules:
 * - Hide Copy, Cut, and Delete when there is no valid selection.
 * - Hide Paste when clipboard is empty.
 * - Show Undo/Redo when history exists.
 * - Show Share when text or selection exists.
 */
fun buildTextEditorOptions(
    state: TextEditorState,
    clipboardHasText: Boolean,
    allowShare: Boolean = true,
    isSensitive: Boolean = false
): List<TextEditorOptionItem> = buildList {
    add(
        TextEditorOptionItem(
            id = TextEditorOptionId.SELECT,
            label = if (state.isSelectionMode || state.hasSelection) "Stop selecting" else "Select"
        )
    )
    if (state.text.isNotEmpty() && !(state.selectionStart == 0 && state.selectionEnd == state.text.length)) {
        add(TextEditorOptionItem(TextEditorOptionId.SELECT_ALL, "Select All"))
    }
    if (state.hasSelection) {
        add(TextEditorOptionItem(TextEditorOptionId.COPY, "Copy"))
        add(TextEditorOptionItem(TextEditorOptionId.CUT, "Cut"))
    }
    if (clipboardHasText) {
        add(TextEditorOptionItem(TextEditorOptionId.PASTE, "Paste"))
    }
    if (state.hasSelection) {
        add(TextEditorOptionItem(TextEditorOptionId.DELETE, "Delete"))
    }
    if (state.canUndo) {
        add(TextEditorOptionItem(TextEditorOptionId.UNDO, "Undo"))
    }
    if (state.canRedo) {
        add(TextEditorOptionItem(TextEditorOptionId.REDO, "Redo"))
    }
    if (allowShare && !isSensitive && (state.hasSelection || state.text.isNotBlank())) {
        add(TextEditorOptionItem(TextEditorOptionId.SHARE, "Share"))
    }
}

private data class EditorSnapshot(
    val text: String,
    val caret: Int,
    val anchor: Int,
    val isSelectionMode: Boolean
)

/**
 * Reusable Kotlin text editing & selection controller for all Nokia OS surfaces:
 * - Browser address bar & search field
 * - Messaging recipient & body textarea
 * - Notes title & body
 * - Contact fields & search bar
 * - Modal input dialogs
 */
class NokiaTextEditor(
    initialText: String = "",
    private val maxUndoEntries: Int = 64,
    private val singleLine: Boolean = false,
    private val isSensitive: Boolean = false
) {
    private var text: String = initialText
    private var caret: Int = initialText.length
    private var anchor: Int = initialText.length
    private var isSelectionMode: Boolean = false
    private var composingStart: Int = -1
    private var composingEnd: Int = -1
    private var preferredCol: Int? = null
    private var maxLength: Int? = null
    private var lastEditTruncated: Boolean = false
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()

    fun setMaxLength(limit: Int?) {
        maxLength = limit?.takeIf { it > 0 }
        lastEditTruncated = false
        val cap = maxLength ?: return
        if (text.length > cap) {
            text = truncateToLimit(text, cap)
            caret = snapToBoundary(caret.coerceIn(0, text.length))
            anchor = snapToBoundary(anchor.coerceIn(0, text.length))
            composingStart = -1
            composingEnd = -1
            lastEditTruncated = true
        }
    }

    fun getMaxLength(): Int? = maxLength

    fun wasLastEditTruncated(): Boolean = lastEditTruncated

    fun snapshot(): TextEditorState = TextEditorState(
        text = text,
        caret = caret,
        anchor = anchor,
        isSelectionMode = isSelectionMode,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
        composingStart = composingStart,
        composingEnd = composingEnd
    )

    fun setText(newText: String, recordUndo: Boolean = false, moveCaretToEnd: Boolean = true) {
        val raw = if (singleLine) newText.replace('\n', ' ').replace('\r', ' ') else newText
        val cap = maxLength
        val sanitized = if (cap != null && raw.length > cap) {
            lastEditTruncated = true
            truncateToLimit(raw, cap)
        } else {
            lastEditTruncated = false
            raw
        }
        if (recordUndo && sanitized != text) pushUndo()
        text = sanitized
        composingStart = -1
        composingEnd = -1
        if (moveCaretToEnd) {
            caret = text.length
            anchor = text.length
            isSelectionMode = false
        } else {
            caret = snapToBoundary(caret.coerceIn(0, text.length))
            anchor = snapToBoundary(anchor.coerceIn(0, text.length))
        }
        preferredCol = null
    }

    fun restoreState(state: TextEditorState) {
        text = state.text
        caret = snapToBoundary(state.caret.coerceIn(0, text.length))
        anchor = snapToBoundary(state.anchor.coerceIn(0, text.length))
        isSelectionMode = state.isSelectionMode
        composingStart = -1
        composingEnd = -1
        preferredCol = null
    }

    fun setSelectionMode(enabled: Boolean) {
        isSelectionMode = enabled
        if (enabled && !hasSelection()) {
            anchor = caret
        }
    }

    fun toggleSelectionMode() {
        if (isSelectionMode || hasSelection()) {
            clearSelection()
        } else {
            anchor = caret
            isSelectionMode = true
        }
    }

    fun clearSelection() {
        anchor = caret
        isSelectionMode = false
    }

    fun hasSelection(): Boolean = anchor != caret

    fun selectedText(): String {
        if (!hasSelection()) return ""
        return text.substring(min(anchor, caret), max(anchor, caret))
    }

    fun moveLeft(extend: Boolean = false) {
        preferredCol = null
        composingStart = -1
        composingEnd = -1
        if (!extend && !isSelectionMode && hasSelection()) {
            val start = min(anchor, caret)
            caret = start
            anchor = start
            return
        }
        applyCursor(prevGrapheme(caret), extend)
    }

    fun moveRight(extend: Boolean = false) {
        preferredCol = null
        composingStart = -1
        composingEnd = -1
        if (!extend && !isSelectionMode && hasSelection()) {
            val end = max(anchor, caret)
            caret = end
            anchor = end
            return
        }
        applyCursor(nextGrapheme(caret), extend)
    }

    fun moveWordLeft(extend: Boolean = false) {
        preferredCol = null
        composingStart = -1
        composingEnd = -1
        var pos = caret
        while (pos > 0) {
            val prev = prevGrapheme(pos)
            if (isWordCluster(text.substring(prev, pos))) break
            pos = prev
        }
        while (pos > 0) {
            val prev = prevGrapheme(pos)
            if (!isWordCluster(text.substring(prev, pos))) break
            pos = prev
        }
        applyCursor(pos, extend)
    }

    fun moveWordRight(extend: Boolean = false) {
        preferredCol = null
        composingStart = -1
        composingEnd = -1
        var pos = caret
        while (pos < text.length) {
            val next = nextGrapheme(pos)
            if (!isWordCluster(text.substring(pos, next))) break
            pos = next
        }
        while (pos < text.length) {
            val next = nextGrapheme(pos)
            if (isWordCluster(text.substring(pos, next))) break
            pos = next
        }
        applyCursor(pos, extend)
    }

    fun moveUp(extend: Boolean = false): Boolean {
        if (singleLine) return false
        composingStart = -1
        composingEnd = -1
        val curStart = lineStartOf(caret)
        val col = preferredCol ?: graphemeColumnOf(caret).also { preferredCol = it }
        if (curStart == 0) {
            if (caret == 0) return false
            applyCursor(0, extend)
            return true
        }
        val prevEnd = curStart - 1
        val prevStart = lineStartOf(prevEnd)
        applyCursor(offsetAtGraphemeColumn(prevStart, prevEnd, col), extend)
        return true
    }

    fun moveDown(extend: Boolean = false): Boolean {
        if (singleLine) return false
        composingStart = -1
        composingEnd = -1
        val curEnd = lineEndOf(caret)
        val col = preferredCol ?: graphemeColumnOf(caret).also { preferredCol = it }
        if (curEnd >= text.length) {
            if (caret == text.length) return false
            applyCursor(text.length, extend)
            return true
        }
        val nextStart = curEnd + 1
        val nextEnd = lineEndOf(nextStart)
        applyCursor(offsetAtGraphemeColumn(nextStart, nextEnd, col), extend)
        return true
    }

    fun moveHome(extend: Boolean = false) {
        preferredCol = null
        applyCursor(lineStartOf(caret), extend)
    }

    fun moveEnd(extend: Boolean = false) {
        preferredCol = null
        applyCursor(lineEndOf(caret), extend)
    }

    fun selectWordAtCaret() {
        preferredCol = null
        var start = caret
        var end = caret
        while (start > 0) {
            val prev = prevGrapheme(start)
            if (!isWordCluster(text.substring(prev, start))) break
            start = prev
        }
        while (end < text.length) {
            val next = nextGrapheme(end)
            if (!isWordCluster(text.substring(end, next))) break
            end = next
        }
        anchor = start
        caret = end
        isSelectionMode = anchor != caret
    }

    fun selectLineAtCaret() {
        preferredCol = null
        anchor = lineStartOf(caret)
        caret = lineEndOf(caret)
        isSelectionMode = anchor != caret
    }

    fun selectAll() {
        preferredCol = null
        anchor = 0
        caret = text.length
        isSelectionMode = text.isNotEmpty()
    }

    fun insertText(input: String, recordUndo: Boolean = true) {
        if (input.isEmpty()) return
        val sanitized = if (singleLine) input.replace('\n', ' ').replace('\r', ' ') else input
        replaceRange(min(anchor, caret), max(anchor, caret), sanitized, recordUndo)
        composingStart = -1
        composingEnd = -1
    }

    /**
     * Multi-tap / T9 support: inserts a composing character at the caret, replacing
     * the previous composing span or any active selection when cycling letters.
     */
    fun applyComposingText(replacement: String, replacePreviousComposing: Boolean) {
        val raw = if (singleLine) replacement.replace('\n', ' ').replace('\r', ' ') else replacement
        val cap = maxLength
        lastEditTruncated = false
        if (replacePreviousComposing && composingStart >= 0 && composingEnd >= composingStart && composingEnd <= text.length) {
            val remaining = if (cap != null) (cap - (text.length - (composingEnd - composingStart))).coerceAtLeast(0) else Int.MAX_VALUE
            val sanitized = if (raw.length > remaining) {
                lastEditTruncated = true
                truncateToLimit(raw, remaining)
            } else raw
            if (sanitized.isEmpty() && raw.isNotEmpty()) return
            text = text.replaceRange(composingStart, composingEnd, sanitized)
            composingEnd = composingStart + sanitized.length
            caret = composingEnd
            anchor = caret
            isSelectionMode = false
        } else {
            val s = min(anchor, caret)
            val e = max(anchor, caret)
            val remaining = if (cap != null) (cap - (text.length - (e - s))).coerceAtLeast(0) else Int.MAX_VALUE
            val sanitized = if (raw.length > remaining) {
                lastEditTruncated = true
                truncateToLimit(raw, remaining)
            } else raw
            if (sanitized.isEmpty() && raw.isNotEmpty()) return
            pushUndo()
            text = text.replaceRange(s, e, sanitized)
            composingStart = s
            composingEnd = s + sanitized.length
            caret = composingEnd
            anchor = caret
            isSelectionMode = false
        }
        preferredCol = null
    }

    fun commitComposing() {
        composingStart = -1
        composingEnd = -1
    }

    fun backspace(): Boolean {
        composingStart = -1
        composingEnd = -1
        if (hasSelection()) {
            return deleteSelection()
        }
        if (caret <= 0) return false
        val prev = prevGrapheme(caret)
        replaceRange(prev, caret, "", recordUndo = true)
        return true
    }

    fun deleteForward(): Boolean {
        composingStart = -1
        composingEnd = -1
        if (hasSelection()) {
            return deleteSelection()
        }
        if (caret >= text.length) return false
        val next = nextGrapheme(caret)
        replaceRange(caret, next, "", recordUndo = true)
        return true
    }

    fun deleteSelection(): Boolean {
        if (!hasSelection()) return false
        replaceRange(min(anchor, caret), max(anchor, caret), "", recordUndo = true)
        return true
    }

    fun copy(clipboard: NokiaClipboard = NokiaClipboard): ClipboardResult {
        if (!hasSelection()) {
            return ClipboardResult(ClipboardStatus.EMPTY, message = "No text selected")
        }
        return clipboard.copySelected(selectedText(), isSensitive = isSensitive)
    }

    fun cut(clipboard: NokiaClipboard = NokiaClipboard): ClipboardResult {
        if (!hasSelection()) {
            return ClipboardResult(ClipboardStatus.EMPTY, message = "No text selected")
        }
        val res = clipboard.cutText(selectedText(), isSensitive = isSensitive)
        if (res.isSuccess) {
            deleteSelection()
        }
        return res
    }

    fun paste(clipboard: NokiaClipboard = NokiaClipboard): ClipboardResult {
        val res = clipboard.pasteText()
        if (res.isSuccess && res.text.isNotEmpty()) {
            insertText(res.text, recordUndo = true)
        }
        return res
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.addLast(EditorSnapshot(text, caret, anchor, isSelectionMode))
        val prev = undoStack.removeLast()
        text = prev.text
        caret = snapToBoundary(prev.caret.coerceIn(0, text.length))
        anchor = snapToBoundary(prev.anchor.coerceIn(0, text.length))
        isSelectionMode = prev.isSelectionMode
        composingStart = -1
        composingEnd = -1
        preferredCol = null
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.addLast(EditorSnapshot(text, caret, anchor, isSelectionMode))
        val next = redoStack.removeLast()
        text = next.text
        caret = snapToBoundary(next.caret.coerceIn(0, text.length))
        anchor = snapToBoundary(next.anchor.coerceIn(0, text.length))
        isSelectionMode = next.isSelectionMode
        composingStart = -1
        composingEnd = -1
        preferredCol = null
        return true
    }

    private fun pushUndo() {
        if (undoStack.size >= maxUndoEntries) {
            undoStack.removeFirst()
        }
        undoStack.addLast(EditorSnapshot(text, caret, anchor, isSelectionMode))
        redoStack.clear()
    }

    private fun replaceRange(start: Int, end: Int, replacement: String, recordUndo: Boolean) {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val cap = maxLength
        val allowed = if (cap != null) (cap - (text.length - (e - s))).coerceAtLeast(0) else Int.MAX_VALUE
        val finalReplacement = if (replacement.length > allowed) {
            lastEditTruncated = true
            truncateToLimit(replacement, allowed)
        } else {
            lastEditTruncated = false
            replacement
        }
        if (finalReplacement.isEmpty() && replacement.isNotEmpty() && s == e) {
            return
        }
        if (recordUndo) pushUndo()
        text = text.replaceRange(s, e, finalReplacement)
        caret = s + finalReplacement.length
        anchor = caret
        isSelectionMode = false
        preferredCol = null
    }

    private fun truncateToLimit(input: String, maxChars: Int): String {
        if (maxChars <= 0 || input.isEmpty()) return ""
        if (input.length <= maxChars) return input
        val it = BreakIterator.getCharacterInstance(Locale.getDefault())
        it.setText(input)
        val safeEnd = if (it.isBoundary(maxChars)) {
            maxChars
        } else {
            val prev = it.preceding(maxChars)
            if (prev == BreakIterator.DONE) 0 else prev
        }
        return if (safeEnd > 0) input.substring(0, safeEnd) else ""
    }

    private fun applyCursor(nextCaret: Int, extend: Boolean) {
        caret = nextCaret.coerceIn(0, text.length)
        if (!extend && !isSelectionMode) {
            anchor = caret
        }
    }

    private fun prevGrapheme(offset: Int): Int {
        if (offset <= 0) return 0
        val it = BreakIterator.getCharacterInstance(Locale.getDefault())
        it.setText(text)
        val res = it.preceding(offset.coerceIn(0, text.length))
        return if (res == BreakIterator.DONE) 0 else res
    }

    private fun nextGrapheme(offset: Int): Int {
        if (offset >= text.length) return text.length
        val it = BreakIterator.getCharacterInstance(Locale.getDefault())
        it.setText(text)
        val res = it.following(offset.coerceIn(0, text.length))
        return if (res == BreakIterator.DONE) text.length else res
    }

    private fun snapToBoundary(offset: Int): Int {
        if (text.isEmpty() || offset <= 0) return 0
        if (offset >= text.length) return text.length
        val it = BreakIterator.getCharacterInstance(Locale.getDefault())
        it.setText(text)
        return if (it.isBoundary(offset)) offset else {
            val prev = it.preceding(offset)
            if (prev == BreakIterator.DONE) 0 else prev
        }
    }

    private fun lineStartOf(offset: Int): Int {
        val idx = offset.coerceIn(0, text.length)
        if (idx == 0) return 0
        val nl = text.lastIndexOf('\n', startIndex = idx - 1)
        return if (nl == -1) 0 else nl + 1
    }

    private fun lineEndOf(offset: Int): Int {
        val idx = offset.coerceIn(0, text.length)
        val nl = text.indexOf('\n', startIndex = idx)
        return if (nl == -1) text.length else nl
    }

    private fun graphemeColumnOf(offset: Int): Int {
        val start = lineStartOf(offset)
        val slice = text.substring(start, offset.coerceIn(start, text.length))
        return countGraphemes(slice)
    }

    private fun offsetAtGraphemeColumn(lineStart: Int, lineEnd: Int, targetCol: Int): Int {
        val slice = text.substring(lineStart, lineEnd)
        val it = BreakIterator.getCharacterInstance(Locale.getDefault())
        it.setText(slice)
        var col = 0
        var pos = it.first()
        while (pos != BreakIterator.DONE && col < targetCol) {
            val next = it.next()
            if (next == BreakIterator.DONE) break
            pos = next
            col += 1
        }
        return (lineStart + (if (pos == BreakIterator.DONE) slice.length else pos)).coerceIn(lineStart, lineEnd)
    }

    companion object {
        fun countGraphemes(input: String): Int {
            if (input.isEmpty()) return 0
            val it = BreakIterator.getCharacterInstance(Locale.getDefault())
            it.setText(input)
            var count = 0
            while (it.next() != BreakIterator.DONE) {
                count += 1
            }
            return count
        }

        fun splitGraphemes(input: String): List<String> {
            if (input.isEmpty()) return emptyList()
            val it = BreakIterator.getCharacterInstance(Locale.getDefault())
            it.setText(input)
            val result = mutableListOf<String>()
            var start = it.first()
            var end = it.next()
            while (end != BreakIterator.DONE) {
                result.add(input.substring(start, end))
                start = end
                end = it.next()
            }
            return result
        }

        private fun isWordCluster(cluster: String): Boolean {
            if (cluster.isEmpty()) return false
            val firstCp = cluster.codePointAt(0)
            return Character.isLetterOrDigit(firstCp) || firstCp == '_'.code
        }
    }
}
