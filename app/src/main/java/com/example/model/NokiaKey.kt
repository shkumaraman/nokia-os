package com.example.model

/**
 * Hardware keypad codes matching pure C17 HAL `NokiaKeyCode` in `hal/nokia_hal.h` (0..21).
 * Zero OS routing or screen logic lives in Kotlin; Android only forwards physical/bezel key events.
 */
enum class NokiaKey(
    val nativeCode: Int,
    val label: String,
    val subLabel: String = ""
) {
    DPAD_UP(1, "▲"),
    DPAD_DOWN(2, "▼"),
    DPAD_LEFT(3, "◀"),
    DPAD_RIGHT(4, "▶"),
    SELECT(5, "OK"),
    SOFT_LEFT(6, "—"),
    SOFT_RIGHT(7, "—"),
    CALL(8, "✆"),
    END_POWER(9, "⏻"),
    NUM_0(10, "0", "⎵"),
    NUM_1(11, "1", "∞"),
    NUM_2(12, "2", "abc"),
    NUM_3(13, "3", "def"),
    NUM_4(14, "4", "ghi"),
    NUM_5(15, "5", "jkl"),
    NUM_6(16, "6", "mno"),
    NUM_7(17, "7", "pqrs"),
    NUM_8(18, "8", "tuv"),
    NUM_9(19, "9", "wxyz"),
    STAR(20, "*", "+"),
    HASH(21, "#", "♪⇧");

    companion object {
        fun fromNativeCode(code: Int): NokiaKey? = entries.firstOrNull { it.nativeCode == code }
    }
}
