#include "NokiaInputController.hpp"

#include <algorithm>
#include <cctype>

#include "../hal/nokia_platform_services.h"

namespace nokia {

namespace {
std::string applyTitleSentenceHint(const std::string& text, size_t caretByte, int32_t inputMode) {
    (void)text;
    (void)caretByte;
    (void)inputMode;
    return {};
}
} // namespace

void NokiaInputController::open(const TextInputConfig& cfg, std::function<void(const std::string&)> onCommit) {
    cfg_ = cfg;
    if (cfg_.langCode.empty()) cfg_.langCode = "en";
    if (cfg_.maxLength <= 0) cfg_.maxLength = 512;
    onCommit_ = std::move(onCommit);
    clipboard_.setProvider(nokia_platform_clipboard_ops());
    editor_ = NokiaTextEditor(cfg_.initialText, 64u);
    inputMode_ = NokiaInputService::defaultModeForType(cfg_.inputType);
    hasPendingTap_ = false;
    pendingKeyChar_ = '\0';
    pendingTapCount_ = 0;
    pendingCharBytes_ = 0;
    lastTapMs_ = 0;
    t9Digits_.clear();
    t9Candidates_.clear();
    t9CandidateIndex_ = 0;
    symbolPickerOpen_ = false;
    symbolTab_ = NokiaInputService::kSymbolTabEmoji;
    symbolInTabBar_ = true;
    symbolIndex_ = 0;
    optionsMenuOpen_ = false;
    optionsIndex_ = 0;
    replaceInitialOnDigit_ = (cfg_.inputType == NokiaInputService::kTypeDate || cfg_.inputType == NokiaInputService::kTypeTime) &&
                             !cfg_.initialText.empty();
    closedAsCancelled_ = false;
    open_ = true;
}

void NokiaInputController::close() {
    open_ = false;
    onCommit_ = nullptr;
    hasPendingTap_ = false;
    t9Digits_.clear();
    t9Candidates_.clear();
    symbolPickerOpen_ = false;
    optionsMenuOpen_ = false;
}

void NokiaInputController::setLanguage(const std::string& langCode) {
    cfg_.langCode = langCode.empty() ? "en" : langCode;
}

void NokiaInputController::tick(uint64_t nowMs) {
    if (!open_ || !hasPendingTap_) return;
    if (nowMs >= lastTapMs_ && (nowMs - lastTapMs_) >= kMultiTapTimeoutMs) {
        commitPendingMultiTap();
    }
}

char NokiaInputController::keyToChar(NokiaKeyCode key) noexcept {
    switch (key) {
        case NOKIA_KEY_NUM_0: return '0';
        case NOKIA_KEY_NUM_1: return '1';
        case NOKIA_KEY_NUM_2: return '2';
        case NOKIA_KEY_NUM_3: return '3';
        case NOKIA_KEY_NUM_4: return '4';
        case NOKIA_KEY_NUM_5: return '5';
        case NOKIA_KEY_NUM_6: return '6';
        case NOKIA_KEY_NUM_7: return '7';
        case NOKIA_KEY_NUM_8: return '8';
        case NOKIA_KEY_NUM_9: return '9';
        case NOKIA_KEY_STAR: return '*';
        case NOKIA_KEY_HASH: return '#';
        default: return '\0';
    }
}

int32_t NokiaInputController::resolvedCaseModeForCaret() const {
    if (inputMode_ != NokiaInputService::kModeAbcTitle) {
        return inputMode_;
    }
    const std::string& s = editor_.text();
    const size_t pos = std::min(editor_.caret(), s.size());
    if (pos == 0) return NokiaInputService::kModeAbcUpper;
    size_t scan = pos;
    while (scan > 0) {
        const unsigned char c = static_cast<unsigned char>(s[scan - 1u]);
        if (c == ' ' || c == '\t') {
            --scan;
            continue;
        }
        if (c == '.' || c == '!' || c == '?' || c == '\n') {
            return NokiaInputService::kModeAbcUpper;
        }
        return NokiaInputService::kModeAbcLower;
    }
    return NokiaInputService::kModeAbcUpper;
}

std::string NokiaInputController::inputModeBadge() const {
    return NokiaInputService::badgeFor(inputMode_, cfg_.langCode);
}

std::string NokiaInputController::displayText() const {
    std::string base = editor_.text();
    if (!t9Digits_.empty() && !t9Candidates_.empty()) {
        const std::string& cand = t9Candidates_[static_cast<size_t>(
            std::clamp<int32_t>(t9CandidateIndex_, 0, static_cast<int32_t>(t9Candidates_.size()) - 1)
        )];
        const size_t pos = std::min(editor_.caret(), base.size());
        base.insert(pos, cand);
    }
    if (!NokiaInputService::isPasswordType(cfg_.inputType)) {
        return base;
    }
    const auto bounds = NokiaTextEditor::graphemeBoundaries(base);
    const size_t count = bounds.empty() ? 0u : (bounds.size() - 1u);
    return std::string(count, '*');
}

size_t NokiaInputController::caretGraphemeIndex() const {
    const std::string& raw = editor_.text();
    const auto bounds = NokiaTextEditor::graphemeBoundaries(raw);
    const size_t c = editor_.caret();
    size_t idx = 0;
    for (size_t i = 0; i + 1u < bounds.size(); ++i) {
        if (bounds[i] < c) {
            idx = i + 1u;
        } else {
            break;
        }
    }
    if (!t9Digits_.empty() && !t9Candidates_.empty()) {
        const std::string& cand = t9Candidates_[static_cast<size_t>(
            std::clamp<int32_t>(t9CandidateIndex_, 0, static_cast<int32_t>(t9Candidates_.size()) - 1)
        )];
        const auto cBounds = NokiaTextEditor::graphemeBoundaries(cand);
        if (cBounds.size() > 1u) {
            idx += (cBounds.size() - 1u);
        }
    }
    return idx;
}

void NokiaInputController::commitPendingMultiTap() {
    hasPendingTap_ = false;
    pendingKeyChar_ = '\0';
    pendingTapCount_ = 0;
    pendingCharBytes_ = 0;
    lastTapMs_ = 0;
}

void NokiaInputController::refreshT9Candidates() {
    t9Candidates_.clear();
    t9CandidateIndex_ = 0;
    if (t9Digits_.empty()) return;
    t9Candidates_ = NokiaInputService::t9Candidates(t9Digits_);
    if (t9Candidates_.empty()) {
        t9Candidates_.push_back(t9Digits_);
    }
}

void NokiaInputController::commitT9Word(bool appendSpace) {
    if (!t9Digits_.empty()) {
        std::string word = t9Digits_;
        if (!t9Candidates_.empty()) {
            const size_t idx = static_cast<size_t>(
                std::clamp<int32_t>(t9CandidateIndex_, 0, static_cast<int32_t>(t9Candidates_.size()) - 1)
            );
            word = t9Candidates_[idx];
        }
        insertBounded(word);
        t9Digits_.clear();
        t9Candidates_.clear();
        t9CandidateIndex_ = 0;
    }
    if (appendSpace) {
        insertBounded(" ");
    }
}

void NokiaInputController::insertBounded(const std::string& chunk) {
    if (chunk.empty()) return;

    if (cfg_.inputType == NokiaInputService::kTypeDate || cfg_.inputType == NokiaInputService::kTypeTime) {
        std::string digits;
        if (!replaceInitialOnDigit_) {
            for (char c : editor_.text()) {
                if (c >= '0' && c <= '9') digits.push_back(c);
            }
        }
        replaceInitialOnDigit_ = false;
        for (char c : chunk) {
            if (c >= '0' && c <= '9') digits.push_back(c);
        }
        const std::string formatted = (cfg_.inputType == NokiaInputService::kTypeDate)
            ? NokiaInputService::formatDateDigits(digits)
            : NokiaInputService::formatTimeDigits(digits);
        editor_.setText(formatted, true);
        return;
    }

    const auto curBounds = NokiaTextEditor::graphemeBoundaries(editor_.text());
    const int32_t curLen = curBounds.size() > 1u ? static_cast<int32_t>(curBounds.size() - 1u) : 0;
    if (curLen >= cfg_.maxLength) return;

    editor_.insertText(chunk);
}

void NokiaInputController::cycleInputMode() {
    commitPendingMultiTap();
    commitT9Word(false);
    if (!NokiaInputService::allowsModeSwitch(cfg_.inputType)) {
        inputMode_ = NokiaInputService::kModeNumeric;
        return;
    }
    if (cfg_.langCode == "en") {
        switch (inputMode_) {
            case NokiaInputService::kModeAbcTitle: inputMode_ = NokiaInputService::kModeAbcLower; break;
            case NokiaInputService::kModeAbcLower: inputMode_ = NokiaInputService::kModeAbcUpper; break;
            case NokiaInputService::kModeAbcUpper: inputMode_ = NokiaInputService::kModeT9Lower; break;
            case NokiaInputService::kModeT9Lower: inputMode_ = NokiaInputService::kModeNumeric; break;
            default: inputMode_ = NokiaInputService::kModeAbcTitle; break;
        }
    } else {
        inputMode_ = NokiaInputService::nextMode(inputMode_);
    }
}

std::vector<std::string> NokiaInputController::optionLabels() const {
    std::vector<std::string> opts;
    opts.emplace_back("Save / OK");
    if (!NokiaInputService::isNumericOnlyType(cfg_.inputType)) {
        opts.emplace_back("Insert symbol");
        opts.emplace_back(std::string("Input: ") + inputModeBadge());
    }
    if (cfg_.multiline) {
        opts.emplace_back("New line");
    }
    opts.emplace_back(editor_.isSelectionMode() ? "End select" : "Select text");
    if (!editor_.text().empty()) {
        opts.emplace_back("Copy");
        opts.emplace_back("Cut");
    }
    opts.emplace_back("Paste");
    if (!editor_.text().empty()) {
        opts.emplace_back("Clear all");
    }
    opts.emplace_back("Cancel");
    return opts;
}

void NokiaInputController::executeOption(int32_t index, uint64_t nowMs) {
    (void)nowMs;
    const auto opts = optionLabels();
    if (index < 0 || index >= static_cast<int32_t>(opts.size())) return;
    const std::string& chosen = opts[static_cast<size_t>(index)];
    if (chosen == "Save / OK") {
        commitPendingMultiTap();
        commitT9Word(false);
        const std::string finalStr = editor_.text();
        auto cb = std::move(onCommit_);
        close();
        if (cb) cb(finalStr);
    } else if (chosen == "Insert symbol") {
        commitPendingMultiTap();
        commitT9Word(false);
        symbolPickerOpen_ = true;
        symbolInTabBar_ = false;
        symbolIndex_ = 0;
    } else if (chosen.rfind("Input: ", 0) == 0) {
        cycleInputMode();
    } else if (chosen == "New line") {
        commitPendingMultiTap();
        commitT9Word(false);
        insertBounded("\n");
    } else if (chosen == "Select text" || chosen == "End select") {
        commitPendingMultiTap();
        commitT9Word(false);
        editor_.toggleSelectionMode();
    } else if (chosen == "Copy") {
        commitPendingMultiTap();
        commitT9Word(false);
        if (!editor_.hasSelection() && !editor_.text().empty()) {
            editor_.selectAll();
        }
        editor_.copy(clipboard_, NokiaInputService::isPasswordType(cfg_.inputType));
        editor_.clearSelection();
    } else if (chosen == "Cut") {
        commitPendingMultiTap();
        commitT9Word(false);
        if (!editor_.hasSelection() && !editor_.text().empty()) {
            editor_.selectAll();
        }
        editor_.cut(clipboard_, NokiaInputService::isPasswordType(cfg_.inputType));
    } else if (chosen == "Paste") {
        commitPendingMultiTap();
        commitT9Word(false);
        editor_.paste(clipboard_);
    } else if (chosen == "Clear all") {
        commitPendingMultiTap();
        replaceInitialOnDigit_ = false;
        t9Digits_.clear();
        t9Candidates_.clear();
        editor_.setText("", true);
    } else if (chosen == "Cancel") {
        close();
        closedAsCancelled_ = true;
    }
}

bool NokiaInputController::handleSymbolPickerKey(NokiaKeyCode key) {
    const auto nav = NokiaInputService::symbolPickerHandleKey(
        symbolTab_,
        symbolInTabBar_,
        symbolIndex_,
        static_cast<int32_t>(key)
    );
    symbolTab_ = nav.activeTab;
    symbolInTabBar_ = nav.inTabBar;
    symbolIndex_ = nav.selectedIndex;

    if (nav.action == NokiaInputService::SymbolPickerAction::CLOSE) {
        symbolPickerOpen_ = false;
        return true;
    }
    if (nav.action == NokiaInputService::SymbolPickerAction::INSERT) {
        const auto& palette = (symbolTab_ == NokiaInputService::kSymbolTabSymbol)
            ? NokiaInputService::symbolPalette()
            : NokiaInputService::emojiPalette();
        if (!palette.empty()) {
            const size_t safeIdx = static_cast<size_t>(
                std::clamp<int32_t>(symbolIndex_, 0, static_cast<int32_t>(palette.size()) - 1)
            );
            insertBounded(palette[safeIdx]);
        }
        symbolPickerOpen_ = false;
        return true;
    }
    return nav.action != NokiaInputService::SymbolPickerAction::NONE;
}

bool NokiaInputController::handleOptionsMenuKey(NokiaKeyCode key, uint64_t nowMs) {
    const auto opts = optionLabels();
    const int32_t count = static_cast<int32_t>(opts.size());
    if (count <= 0) {
        optionsMenuOpen_ = false;
        return true;
    }
    switch (key) {
        case NOKIA_KEY_UP:
            optionsIndex_ = (optionsIndex_ - 1 + count) % count;
            return true;
        case NOKIA_KEY_DOWN:
            optionsIndex_ = (optionsIndex_ + 1) % count;
            return true;
        case NOKIA_KEY_SELECT:
        case NOKIA_KEY_SOFT_LEFT: {
            const int32_t chosen = std::clamp<int32_t>(optionsIndex_, 0, count - 1);
            optionsMenuOpen_ = false;
            executeOption(chosen, nowMs);
            return true;
        }
        case NOKIA_KEY_SOFT_RIGHT:
        case NOKIA_KEY_END:
            optionsMenuOpen_ = false;
            return true;
        default:
            return true;
    }
}

InputKeyOutcome NokiaInputController::handleKey(NokiaKeyCode key, bool isLongPress, int32_t /*repeatCount*/, uint64_t nowMs) {
    if (!open_) return InputKeyOutcome::NONE;
    (void)applyTitleSentenceHint;

    if (symbolPickerOpen_) {
        handleSymbolPickerKey(key);
        return InputKeyOutcome::HANDLED;
    }

    if (optionsMenuOpen_) {
        const bool wasOpen = open_;
        handleOptionsMenuKey(key, nowMs);
        if (wasOpen && !open_) {
            const bool cancelled = closedAsCancelled_;
            closedAsCancelled_ = false;
            return cancelled ? InputKeyOutcome::CANCELLED : InputKeyOutcome::CONFIRMED;
        }
        return InputKeyOutcome::HANDLED;
    }

    // Check auto-commit before processing next key
    tick(nowMs);

    if (key == NOKIA_KEY_END) {
        close();
        return InputKeyOutcome::CANCELLED;
    }

    if (key == NOKIA_KEY_SOFT_LEFT) {
        commitPendingMultiTap();
        optionsMenuOpen_ = true;
        optionsIndex_ = 0;
        return InputKeyOutcome::HANDLED;
    }

    if (key == NOKIA_KEY_SOFT_RIGHT) {
        commitPendingMultiTap();
        replaceInitialOnDigit_ = false;
        if (!t9Digits_.empty()) {
            t9Digits_.pop_back();
            refreshT9Candidates();
            return InputKeyOutcome::HANDLED;
        }
        if (cfg_.inputType == NokiaInputService::kTypeDate || cfg_.inputType == NokiaInputService::kTypeTime) {
            std::string digits;
            for (char c : editor_.text()) {
                if (c >= '0' && c <= '9') digits.push_back(c);
            }
            if (!digits.empty()) {
                digits.pop_back();
                const std::string formatted = (cfg_.inputType == NokiaInputService::kTypeDate)
                    ? NokiaInputService::formatDateDigits(digits)
                    : NokiaInputService::formatTimeDigits(digits);
                editor_.setText(formatted, true);
                return InputKeyOutcome::HANDLED;
            }
        }
        if (editor_.hasSelection() || !editor_.text().empty()) {
            if (isLongPress) {
                editor_.setText("", true);
            } else {
                editor_.backspace();
            }
            return InputKeyOutcome::HANDLED;
        }
        close();
        return InputKeyOutcome::CANCELLED;
    }

    if (key == NOKIA_KEY_SELECT) {
        commitPendingMultiTap();
        if (!t9Digits_.empty()) {
            commitT9Word(false);
            return InputKeyOutcome::HANDLED;
        }
        if (!cfg_.allowEmpty && editor_.text().empty()) {
            return InputKeyOutcome::HANDLED;
        }
        const std::string finalStr = editor_.text();
        auto cb = std::move(onCommit_);
        close();
        if (cb) cb(finalStr);
        return InputKeyOutcome::CONFIRMED;
    }

    if (key == NOKIA_KEY_HASH) {
        cycleInputMode();
        return InputKeyOutcome::HANDLED;
    }

    if (key == NOKIA_KEY_STAR) {
        commitPendingMultiTap();
        if (!t9Digits_.empty() && !t9Candidates_.empty()) {
            t9CandidateIndex_ = (t9CandidateIndex_ + 1) % static_cast<int32_t>(t9Candidates_.size());
            return InputKeyOutcome::HANDLED;
        }
        if (NokiaInputService::isNumericOnlyType(cfg_.inputType)) {
            if (cfg_.inputType == NokiaInputService::kTypePhone) {
                insertBounded(isLongPress ? "+" : "*");
            }
            return InputKeyOutcome::HANDLED;
        }
        // Open full-screen edge-to-edge active-theme Symbol Picker
        symbolPickerOpen_ = true;
        symbolTab_ = NokiaInputService::kSymbolTabEmoji;
        symbolInTabBar_ = false;
        symbolIndex_ = 0;
        return InputKeyOutcome::HANDLED;
    }

    if (key == NOKIA_KEY_LEFT) {
        commitPendingMultiTap();
        replaceInitialOnDigit_ = false;
        if (!t9Digits_.empty()) {
            t9Digits_.pop_back();
            refreshT9Candidates();
        } else {
            editor_.moveLeft(editor_.isSelectionMode());
        }
        return InputKeyOutcome::HANDLED;
    }
    if (key == NOKIA_KEY_RIGHT) {
        replaceInitialOnDigit_ = false;
        if (hasPendingTap_) {
            commitPendingMultiTap();
        } else if (!t9Digits_.empty()) {
            commitT9Word(false);
        } else {
            editor_.moveRight(editor_.isSelectionMode());
        }
        return InputKeyOutcome::HANDLED;
    }
    if (key == NOKIA_KEY_UP) {
        commitPendingMultiTap();
        if (!t9Candidates_.empty()) {
            const int32_t n = static_cast<int32_t>(t9Candidates_.size());
            t9CandidateIndex_ = (t9CandidateIndex_ - 1 + n) % n;
        } else {
            editor_.moveUp(editor_.isSelectionMode());
        }
        return InputKeyOutcome::HANDLED;
    }
    if (key == NOKIA_KEY_DOWN) {
        commitPendingMultiTap();
        if (!t9Candidates_.empty()) {
            const int32_t n = static_cast<int32_t>(t9Candidates_.size());
            t9CandidateIndex_ = (t9CandidateIndex_ + 1) % n;
        } else {
            editor_.moveDown(editor_.isSelectionMode());
        }
        return InputKeyOutcome::HANDLED;
    }

    const char ch = keyToChar(key);
    if (ch >= '0' && ch <= '9') {
        if (inputMode_ == NokiaInputService::kModeNumeric ||
            NokiaInputService::isNumericOnlyType(cfg_.inputType)) {
            commitPendingMultiTap();
            commitT9Word(false);
            insertBounded(std::string(1, ch));
            return InputKeyOutcome::HANDLED;
        }

        if (isLongPress) {
            commitPendingMultiTap();
            commitT9Word(false);
            insertBounded(std::string(1, ch));
            return InputKeyOutcome::HANDLED;
        }

        if (inputMode_ == NokiaInputService::kModeT9Lower) {
            commitPendingMultiTap();
            if (ch == '0') {
                commitT9Word(true);
            } else if (ch == '1') {
                commitT9Word(false);
                insertBounded(".");
            } else if (t9Digits_.size() < 20u) {
                t9Digits_.push_back(ch);
                refreshT9Candidates();
            }
            return InputKeyOutcome::HANDLED;
        }

        // Standard multi-tap (Abc / abc / ABC / regional scripts)
        const bool sameKeyInWindow = hasPendingTap_ &&
            pendingKeyChar_ == ch &&
            nowMs >= lastTapMs_ &&
            (nowMs - lastTapMs_) < kMultiTapTimeoutMs;
        if (sameKeyInWindow) {
            pendingTapCount_++;
            // Replace previous pending grapheme atomically
            for (size_t i = 0; i < 1u; ++i) {
                editor_.backspace();
            }
            const int32_t effectiveMode = resolvedCaseModeForCaret();
            const std::string glyph = NokiaInputService::charForMultiTap(
                ch, pendingTapCount_, effectiveMode, cfg_.langCode
            );
            editor_.insertText(glyph);
            pendingCharBytes_ = glyph.size();
            lastTapMs_ = nowMs;
        } else {
            commitPendingMultiTap();
            const int32_t effectiveMode = resolvedCaseModeForCaret();
            const std::string glyph = NokiaInputService::charForMultiTap(
                ch, 0, effectiveMode, cfg_.langCode
            );
            insertBounded(glyph);
            hasPendingTap_ = true;
            pendingKeyChar_ = ch;
            pendingTapCount_ = 0;
            pendingCharBytes_ = glyph.size();
            lastTapMs_ = nowMs;
        }
        return InputKeyOutcome::HANDLED;
    }

    return InputKeyOutcome::NONE;
}

} // namespace nokia
