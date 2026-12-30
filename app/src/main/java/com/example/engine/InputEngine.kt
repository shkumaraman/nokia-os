package com.example.engine

import com.example.model.S40Key
import com.example.nativeos.NokiaNativeBridge

enum class TextInputMode(val badge: String) {
    ABC_TITLE("Abc"),
    ABC_LOWER("abc"),
    ABC_UPPER("ABC"),
    T9_LOWER("T9"),
    NUMERIC("123");

    fun next(): TextInputMode {
        val nextOrd = NokiaNativeBridge.inputNextMode(ordinal)
        return entries.getOrNull(nextOrd) ?: ABC_TITLE
    }
}

/**
 * OS-level keypad input type contract (mirrors Android InputType semantics).
 * Tells the Nokia keypad, header badge, and bottom-sheet dialogs which mode
 * to start in and whether '#' is allowed to switch into letters.
 */
enum class NokiaInputType(val id: Int) {
    TEXT(0),
    NUMBER(1),
    PHONE(2),
    PASSWORD(3),
    PIN(4),
    DATE(5),
    TIME(6),
    EMAIL(7),
    URL(8);

    fun defaultMode(): TextInputMode {
        val ord = NokiaNativeBridge.inputDefaultModeForType(id)
        return TextInputMode.entries.getOrNull(ord) ?: TextInputMode.ABC_TITLE
    }

    val isNumericOnly: Boolean
        get() = NokiaNativeBridge.inputIsNumericOnlyType(id)

    val isPassword: Boolean
        get() = NokiaNativeBridge.inputIsPasswordType(id)

    val allowsModeSwitch: Boolean
        get() = NokiaNativeBridge.inputAllowsModeSwitch(id)

    fun formatDigits(raw: String): String = when (this) {
        DATE -> NokiaNativeBridge.inputFormatDateDigits(raw)
        TIME -> NokiaNativeBridge.inputFormatTimeDigits(raw)
        NUMBER, PIN -> raw.filter { it.isDigit() }
        PHONE -> raw.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        else -> raw
    }

    companion object {
        fun fromId(id: Int): NokiaInputType = entries.firstOrNull { it.id == id } ?: TEXT

        fun fromHtmlType(htmlType: String): NokiaInputType =
            fromId(NokiaNativeBridge.inputTypeFromHtmlType(htmlType))
    }
}

/**
 * Authentic multi-tap + T9 predictive text engine for S40 numeric keypad input.
 */
object InputEngine {
    private val keyMap = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2',
        'd' to '3', 'e' to '3', 'f' to '3',
        'g' to '4', 'h' to '4', 'i' to '4',
        'j' to '5', 'k' to '5', 'l' to '5',
        'm' to '6', 'n' to '6', 'o' to '6',
        'p' to '7', 'q' to '7', 'r' to '7', 's' to '7',
        't' to '8', 'u' to '8', 'v' to '8',
        'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9'
    )

    private val t9Words = listOf(
        "a", "about", "after", "again", "all", "am", "an", "and", "any", "app", "are", "as", "at",
        "back", "be", "because", "been", "before", "best", "blue", "book", "busy", "but", "by", "bye",
        "call", "came", "can", "car", "card", "chat", "check", "classic", "clock", "code", "coffee", "come", "cool",
        "day", "dear", "did", "do", "done", "down", "draft",
        "eat", "email", "end", "enjoy", "even", "ever", "exit",
        "fast", "feel", "file", "find", "fine", "first", "five", "for", "free", "friend", "from", "fun",
        "game", "get", "give", "go", "going", "good", "got", "great",
        "had", "happy", "has", "have", "he", "hello", "help", "her", "here", "hey", "hi", "home", "hope", "hour", "how",
        "i", "if", "in", "info", "into", "is", "it", "its",
        "java", "just",
        "keep", "key", "kind", "know",
        "late", "later", "let", "life", "like", "line", "link", "list", "live", "lock", "long", "look", "love",
        "made", "mail", "make", "man", "many", "may", "me", "meet", "menu", "message", "miss", "mobile", "more", "morning", "most", "much", "music", "my",
        "name", "near", "need", "new", "next", "nice", "night", "no", "nokia", "not", "note", "now", "number",
        "of", "off", "ok", "old", "on", "one", "only", "open", "or", "other", "our", "out", "over",
        "page", "part", "party", "phone", "photo", "plan", "play", "please", "pm", "put",
        "quick", "quite",
        "radio", "read", "ready", "real", "reply", "right", "ring", "room", "run",
        "said", "same", "save", "say", "school", "see", "send", "sent", "set", "she", "shop", "short", "should", "show", "silent", "sim", "snake", "so", "some", "soon", "sorry", "sound", "space", "start", "stay", "still", "stop", "sure",
        "take", "talk", "tea", "tell", "text", "than", "thank", "thanks", "that", "the", "their", "them", "then", "there", "these", "they", "thing", "think", "this", "time", "to", "today", "tomorrow", "tone", "tonight", "too", "top", "try", "two",
        "up", "update", "us", "use", "user",
        "very", "video", "view", "voice",
        "wait", "walk", "want", "was", "watch", "way", "we", "web", "week", "welcome", "well", "went", "were", "what", "when", "where", "which", "who", "why", "will", "with", "word", "work", "world", "would", "write",
        "yes", "yet", "you", "your"
    )

    private val t9Index: Map<String, List<String>> by lazy {
        t9Words.groupBy { word ->
            word.mapNotNull { keyMap[it] }.joinToString("")
        }
    }

    fun getT9Candidates(digits: String): List<String> {
        if (digits.isEmpty()) return emptyList()
        NokiaNativeBridge.inputT9CandidatesNative(digits)?.let { return it }
        val exact = t9Index[digits].orEmpty()
        val prefix = t9Words.filter { w ->
            val d = w.mapNotNull { keyMap[it] }.joinToString("")
            d.startsWith(digits) && w !in exact
        }.take(5)
        return (exact + prefix).distinct()
    }

    private fun isDevanagariLanguage(language: com.example.model.S40Language): Boolean =
        language == com.example.model.S40Language.HI ||
            language == com.example.model.S40Language.MR ||
            language == com.example.model.S40Language.NE ||
            language == com.example.model.S40Language.SA ||
            language == com.example.model.S40Language.MAI ||
            language == com.example.model.S40Language.KOK ||
            language == com.example.model.S40Language.DOI ||
            language == com.example.model.S40Language.BRX

    private fun charsForLanguage(key: S40Key, language: com.example.model.S40Language): String {
        if (isDevanagariLanguage(language)) {
            return when (key) {
                S40Key.NUM_1 -> "ािीुूेैोौ्ंँ.,?!1"
                S40Key.NUM_2 -> "अआइईउऊएऐ2"
                S40Key.NUM_3 -> "ओऔकखगघङ3"
                S40Key.NUM_4 -> "चछजझञ4"
                S40Key.NUM_5 -> "टठडढण5"
                S40Key.NUM_6 -> "तथदधन6"
                S40Key.NUM_7 -> "पफबभम7"
                S40Key.NUM_8 -> "यरलव8"
                S40Key.NUM_9 -> "शषसह9"
                S40Key.NUM_0 -> " 0"
                S40Key.STAR -> "*+.,"
                else -> key.multiTapChars
            }
        }
        val extra = when (language) {
            com.example.model.S40Language.ES -> when (key) {
                S40Key.NUM_2 -> "á"
                S40Key.NUM_3 -> "é"
                S40Key.NUM_4 -> "í"
                S40Key.NUM_6 -> "óñ"
                S40Key.NUM_8 -> "úü"
                else -> ""
            }
            com.example.model.S40Language.FR -> when (key) {
                S40Key.NUM_2 -> "àâç"
                S40Key.NUM_3 -> "éèêë"
                S40Key.NUM_4 -> "îï"
                S40Key.NUM_6 -> "ô"
                S40Key.NUM_8 -> "ùûü"
                else -> ""
            }
            com.example.model.S40Language.DE -> when (key) {
                S40Key.NUM_2 -> "ä"
                S40Key.NUM_6 -> "ö"
                S40Key.NUM_7 -> "ß"
                S40Key.NUM_8 -> "ü"
                else -> ""
            }
            else -> ""
        }
        val base = key.multiTapChars
        return if (extra.isEmpty()) base else base.dropLast(1) + extra + base.lastOrNull().orEmpty()
    }

    private fun Char?.orEmpty(): String = this?.toString() ?: ""

    private fun keyToAsciiChar(key: S40Key): Char? = when (key) {
        S40Key.NUM_0 -> '0'
        S40Key.NUM_1 -> '1'
        S40Key.NUM_2 -> '2'
        S40Key.NUM_3 -> '3'
        S40Key.NUM_4 -> '4'
        S40Key.NUM_5 -> '5'
        S40Key.NUM_6 -> '6'
        S40Key.NUM_7 -> '7'
        S40Key.NUM_8 -> '8'
        S40Key.NUM_9 -> '9'
        S40Key.STAR -> '*'
        S40Key.HASH -> '#'
        else -> null
    }

    fun badgeFor(mode: TextInputMode, language: com.example.model.S40Language): String {
        return NokiaNativeBridge.inputBadgeFor(mode.ordinal, language.code)
    }

    fun charForMultiTap(
        key: S40Key,
        tapCount: Int,
        mode: TextInputMode,
        language: com.example.model.S40Language = com.example.model.S40Language.EN
    ): Char? {
        keyToAsciiChar(key)?.let { ch ->
            val nativeRes = NokiaNativeBridge.inputCharForMultiTapNative(ch, tapCount, mode.ordinal, language.code)
            if (nativeRes != null) return nativeRes
        }
        if (mode == TextInputMode.NUMERIC) {
            return when (key) {
                S40Key.NUM_0 -> '0'
                S40Key.NUM_1 -> '1'
                S40Key.NUM_2 -> '2'
                S40Key.NUM_3 -> '3'
                S40Key.NUM_4 -> '4'
                S40Key.NUM_5 -> '5'
                S40Key.NUM_6 -> '6'
                S40Key.NUM_7 -> '7'
                S40Key.NUM_8 -> '8'
                S40Key.NUM_9 -> '9'
                S40Key.STAR -> '+'
                S40Key.HASH -> '#'
                else -> null
            }
        }
        val chars = charsForLanguage(key, language)
        if (chars.isEmpty()) return null
        val raw = chars[tapCount % chars.length]
        if (isDevanagariLanguage(language)) return raw
        return when (mode) {
            TextInputMode.ABC_UPPER -> raw.uppercaseChar()
            TextInputMode.ABC_LOWER -> raw.lowercaseChar()
            TextInputMode.ABC_TITLE -> raw.uppercaseChar()
            else -> raw
        }
    }

    val emojiPalette: List<String>
        get() = NokiaNativeBridge.inputEmojiPalette()

    val commonSymbols: List<String>
        get() = NokiaNativeBridge.inputSymbolPalette()

    const val SYMBOL_PICKER_COLUMNS = NokiaNativeBridge.SYMBOL_PICKER_COLUMNS
}
