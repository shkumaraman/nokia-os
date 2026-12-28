package com.example.browser

import com.example.engine.InputEngine
import com.example.engine.TextInputMode
import com.example.model.S40Key
import com.example.model.S40Language

data class BrowserAddressEditorState(
    val text: String = "",
    val inputMode: TextInputMode = TextInputMode.ABC_LOWER,
    val t9Digits: String = "",
    val t9Candidates: List<String> = emptyList(),
    val t9CandidateIndex: Int = 0
)

/**
 * Physical keypad multi-tap + T9 + numeric URL/search bar adapter.
 * Allows entering URLs and web queries purely from Nokia hardware keys without a touch keyboard.
 */
class BrowserInputAdapter {
    private var lastTapKey: S40Key? = null
    private var lastTapMs: Long = 0L
    private var lastTapCount: Int = 0

    fun resetTap() {
        lastTapKey = null
        lastTapMs = 0L
        lastTapCount = 0
    }

    fun handleAddressKey(
        state: BrowserAddressEditorState,
        key: S40Key,
        language: S40Language,
        nowMs: Long = System.currentTimeMillis()
    ): BrowserAddressEditorState {
        if (key == S40Key.HASH) {
            resetTap()
            val committed = commitT9(state)
            return committed.copy(inputMode = committed.inputMode.next())
        }

        if (key == S40Key.STAR) {
            resetTap()
            if (state.inputMode == TextInputMode.T9_LOWER && state.t9Candidates.isNotEmpty()) {
                return state.copy(t9CandidateIndex = (state.t9CandidateIndex + 1) % state.t9Candidates.size)
            }
            return state.copy(text = state.text + ".")
        }

        if (state.inputMode == TextInputMode.T9_LOWER) {
            return when (key) {
                S40Key.NUM_0 -> {
                    val c = commitT9(state)
                    c.copy(text = c.text + " ")
                }
                S40Key.NUM_1 -> {
                    val c = commitT9(state)
                    c.copy(text = c.text + ".")
                }
                S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4, S40Key.NUM_5,
                S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                    val nextDigits = state.t9Digits + key.label
                    val cands = InputEngine.getT9Candidates(nextDigits)
                    state.copy(t9Digits = nextDigits, t9Candidates = cands, t9CandidateIndex = 0)
                }
                else -> state
            }
        }

        if (key !in setOf(
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9
            )
        ) {
            return state
        }

        val chars = urlCharsForKey(key, state.inputMode, language)
        if (chars.isEmpty()) return state

        val sameTap = (lastTapKey == key && (nowMs - lastTapMs) < 850L && state.text.isNotEmpty())
        val nextCount = if (sameTap) lastTapCount + 1 else 0
        val ch = chars[nextCount % chars.length]
        lastTapKey = key
        lastTapMs = nowMs
        lastTapCount = nextCount

        val nextText = if (sameTap) state.text.dropLast(1) + ch else state.text + ch
        return state.copy(text = nextText)
    }

    fun backspace(state: BrowserAddressEditorState): BrowserAddressEditorState {
        resetTap()
        if (state.t9Digits.isNotEmpty()) {
            val nd = state.t9Digits.dropLast(1)
            return state.copy(
                t9Digits = nd,
                t9Candidates = InputEngine.getT9Candidates(nd),
                t9CandidateIndex = 0
            )
        }
        return if (state.text.isNotEmpty()) state.copy(text = state.text.dropLast(1)) else state
    }

    fun commitT9(state: BrowserAddressEditorState): BrowserAddressEditorState {
        if (state.t9Digits.isEmpty()) return state
        val word = state.t9Candidates.getOrNull(state.t9CandidateIndex) ?: state.t9Digits
        return state.copy(
            text = state.text + word,
            t9Digits = "",
            t9Candidates = emptyList(),
            t9CandidateIndex = 0
        )
    }

    private fun urlCharsForKey(key: S40Key, mode: TextInputMode, language: S40Language): String {
        if (mode == TextInputMode.NUMERIC) {
            return key.label
        }
        if (key == S40Key.NUM_1) return "./:-_?=&@1"
        if (key == S40Key.NUM_0) return " 0"
        val ch = InputEngine.charForMultiTap(key, 0, mode, language)
        return when (key) {
            S40Key.NUM_2 -> if (mode == TextInputMode.ABC_UPPER) "ABC2" else "abc2"
            S40Key.NUM_3 -> if (mode == TextInputMode.ABC_UPPER) "DEF3" else "def3"
            S40Key.NUM_4 -> if (mode == TextInputMode.ABC_UPPER) "GHI4" else "ghi4"
            S40Key.NUM_5 -> if (mode == TextInputMode.ABC_UPPER) "JKL5" else "jkl5"
            S40Key.NUM_6 -> if (mode == TextInputMode.ABC_UPPER) "MNO6" else "mno6"
            S40Key.NUM_7 -> if (mode == TextInputMode.ABC_UPPER) "PQRS7" else "pqrs7"
            S40Key.NUM_8 -> if (mode == TextInputMode.ABC_UPPER) "TUV8" else "tuv8"
            S40Key.NUM_9 -> if (mode == TextInputMode.ABC_UPPER) "WXYZ9" else "wxyz9"
            else -> ch?.toString().orEmpty()
        }
    }
}
