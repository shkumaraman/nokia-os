package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.nativeos.NokiaNativeBridge

enum class S40Key(
    val label: String,
    val subLabel: String = "",
    val multiTapChars: String = ""
) {
    SOFT_LEFT("—"),
    SOFT_RIGHT("—"),
    DPAD_UP("▲"),
    DPAD_DOWN("▼"),
    DPAD_LEFT("◄"),
    DPAD_RIGHT("►"),
    SELECT("OK"),
    CALL("CALL"),
    END_POWER("END"),
    NUM_1("1", "o_o", ".,?!1-'\"@:;/()_+&%*"),
    NUM_2("2", "abc", "abc2"),
    NUM_3("3", "def", "def3"),
    NUM_4("4", "ghi", "ghi4"),
    NUM_5("5", "jkl", "jkl5"),
    NUM_6("6", "mno", "mno6"),
    NUM_7("7", "pqrs", "pqrs7"),
    NUM_8("8", "tuv", "tuv8"),
    NUM_9("9", "wxyz", "wxyz9"),
    STAR("*", "+", "*+"),
    NUM_0("0", "␣", " 0"),
    HASH("#", "⇧", "#")
}

/**
 * Single authentic unified handset profile: Nokia 112FE (Series 40 6th Edition).
 */
enum class S40ModelProfile(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val edition: String,
    val releaseYear: Int,
    val rmCode: String,
    val firmware: String,
    val shellTopColor: Color,
    val shellBottomColor: Color,
    val railColor: Color,
    val keyBgColor: Color,
    val keyTextColor: Color,
    val keyBacklightColor: Color,
    val dpadAccentColor: Color,
    val defaultThemeId: String,
    val defaultWallpaperId: String,
    val defaultOperator: String,
    val hasActiveStandbyDefault: Boolean,
    val hasGpsPositioningLog: Boolean,
    val hasStereoWidening: Boolean,
    val hasFlashLite3: Boolean,
    val hasDedicatedMusicAccent: Boolean,
    val supportsMultipleAlarms: Boolean,
    val defaultUpShortcut: String,
    val defaultDownShortcut: String,
    val defaultLeftShortcut: String,
    val defaultRightShortcut: String
) {
    NOKIA_112FE(
        id = "112fe",
        displayName = "Nokia 112FE",
        shortBadge = "112FE",
        edition = "Series 40 6th Ed.",
        releaseYear = 2012,
        rmCode = "RM-112",
        firmware = "v12.04",
        shellTopColor = Color(0xFF1A1E26),
        shellBottomColor = Color(0xFF0E1117),
        railColor = Color(0xFFB7C4D4),
        keyBgColor = Color(0xFF222732),
        keyTextColor = Color(0xFFF1F5FA),
        keyBacklightColor = Color(0xFF66C2FF),
        dpadAccentColor = Color(0xFFD5DFEA),
        defaultThemeId = "nokia_blue",
        defaultWallpaperId = "nokia_blue",
        defaultOperator = "NOKIA",
        hasActiveStandbyDefault = false,
        hasGpsPositioningLog = true,
        hasStereoWidening = true,
        hasFlashLite3 = true,
        hasDedicatedMusicAccent = false,
        supportsMultipleAlarms = true,
        defaultUpShortcut = "camera",
        defaultDownShortcut = "contacts",
        defaultLeftShortcut = "create_sms",
        defaultRightShortcut = "browser"
    );

    companion object {
        fun fromId(@Suppress("UNUSED_PARAMETER") id: String): S40ModelProfile = NOKIA_112FE
    }
}

enum class S40ThemePreset(
    val id: String,
    val displayName: String,
    val statusBarBg: Color,
    val headerBgTop: Color,
    val headerBgBottom: Color,
    val screenBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val highlightTop: Color,
    val highlightBottom: Color,
    val highlightText: Color,
    val dividerColor: Color,
    val softkeyBgTop: Color,
    val softkeyBgBottom: Color,
    val softkeyText: Color,
    val accent: Color,
    val standbyClockColor: Color
) {
    NOKIA_BLUE(
        id = "nokia_blue",
        displayName = "Nokia Blue",
        statusBarBg = Color(0xFF082E66),
        headerBgTop = Color(0xFF1F7FE0),
        headerBgBottom = Color(0xFF0C4899),
        screenBg = Color(0xFFF6F9FE),
        textPrimary = Color(0xFF0D1D34),
        textSecondary = Color(0xFF526885),
        highlightTop = Color(0xFF2F94FF),
        highlightBottom = Color(0xFF0D5DC4),
        highlightText = Color.White,
        dividerColor = Color(0xFFDCE6F4),
        softkeyBgTop = Color(0xFF1668C4),
        softkeyBgBottom = Color(0xFF093675),
        softkeyText = Color.White,
        accent = Color(0xFF1472D4),
        standbyClockColor = Color.White
    ),
    MIDNIGHT_SLATE(
        id = "xpress_red",
        displayName = "Midnight Red",
        statusBarBg = Color(0xFF140D11),
        headerBgTop = Color(0xFFD1263B),
        headerBgBottom = Color(0xFF7D1121),
        screenBg = Color(0xFF121218),
        textPrimary = Color(0xFFF5F6F8),
        textSecondary = Color(0xFFA7ABB5),
        highlightTop = Color(0xFFEA3E52),
        highlightBottom = Color(0xFFA4192A),
        highlightText = Color.White,
        dividerColor = Color(0xFF272733),
        softkeyBgTop = Color(0xFF2B161E),
        softkeyBgBottom = Color(0xFF120B0E),
        softkeyText = Color(0xFFFFDCE0),
        accent = Color(0xFFE63946),
        standbyClockColor = Color.White
    ),
    EMERALD_SILK(
        id = "emerald_silk",
        displayName = "Emerald Silk",
        statusBarBg = Color(0xFF073B33),
        headerBgTop = Color(0xFF189980),
        headerBgBottom = Color(0xFF0B6052),
        screenBg = Color(0xFFF2FAF8),
        textPrimary = Color(0xFF0A2A24),
        textSecondary = Color(0xFF426B62),
        highlightTop = Color(0xFF21B097),
        highlightBottom = Color(0xFF0C7866),
        highlightText = Color.White,
        dividerColor = Color(0xFFCDE5DF),
        softkeyBgTop = Color(0xFF127A67),
        softkeyBgBottom = Color(0xFF084239),
        softkeyText = Color.White,
        accent = Color(0xFF118872),
        standbyClockColor = Color.White
    ),
    GRAPHITE_SILVER(
        id = "graphite_silver",
        displayName = "Graphite Silver",
        statusBarBg = Color(0xFF181D24),
        headerBgTop = Color(0xFF4D5868),
        headerBgBottom = Color(0xFF252D37),
        screenBg = Color(0xFFF2F4F7),
        textPrimary = Color(0xFF151C24),
        textSecondary = Color(0xFF56606D),
        highlightTop = Color(0xFF4A8FD6),
        highlightBottom = Color(0xFF245994),
        highlightText = Color.White,
        dividerColor = Color(0xFFD3DAE3),
        softkeyBgTop = Color(0xFF39424F),
        softkeyBgBottom = Color(0xFF1A2028),
        softkeyText = Color.White,
        accent = Color(0xFF2F6DB3),
        standbyClockColor = Color.White
    ),
    WARM_AMBER(
        id = "warm_amber",
        displayName = "Sunset Amber",
        statusBarBg = Color(0xFF522D08),
        headerBgTop = Color(0xFFE68409),
        headerBgBottom = Color(0xFF9C4E05),
        screenBg = Color(0xFFFFFBF4),
        textPrimary = Color(0xFF2B1805),
        textSecondary = Color(0xFF75522F),
        highlightTop = Color(0xFFF59E0B),
        highlightBottom = Color(0xFFB85609),
        highlightText = Color.White,
        dividerColor = Color(0xFFEDE0CC),
        softkeyBgTop = Color(0xFFBD6708),
        softkeyBgBottom = Color(0xFF693704),
        softkeyText = Color.White,
        accent = Color(0xFFD97706),
        standbyClockColor = Color.White
    );

    val isDark: Boolean
        get() = NokiaNativeBridge.themePaletteForId(id).isDark

    val matchingWallpaperId: String
        get() = NokiaNativeBridge.themeMatchingWallpaper(id)

    val matchingWallpaper: S40Wallpaper
        get() = S40Wallpaper.fromId(matchingWallpaperId)

    companion object {
        fun fromId(id: String): S40ThemePreset {
            val resolved = NokiaNativeBridge.themeResolveId(id)
            return entries.find { it.id == resolved } ?: NOKIA_BLUE
        }
    }
}

enum class S40Wallpaper(val id: String, val displayName: String, val drawableRes: Int) {
    NOKIA_BLUE("nokia_blue", "Blue Silk Wave", R.drawable.wallpaper_nokia_blue_1798476218116),
    XPRESS_RED("xpress_red", "Red Soundwave", R.drawable.wallpaper_xpress_red_1798476216916),
    EMERALD_SILK("emerald_silk", "Emerald Silk", R.drawable.wallpaper_emerald_silk_1798476232432),
    GRAPHITE_SILVER("graphite_silver", "Brushed Titanium", R.drawable.wallpaper_graphite_silver_1798476234235),
    WARM_AMBER("warm_amber", "Sunset Amber", R.drawable.wallpaper_sunset_amber_1798605570943);

    companion object {
        fun fromId(id: String): S40Wallpaper {
            val resolved = NokiaNativeBridge.themeResolveId(id)
            return entries.find { it.id == resolved } ?: NOKIA_BLUE
        }
    }
}

enum class S40ProfileId(val id: String, val displayName: String) {
    GENERAL("general", "General"),
    SILENT("silent", "Silent"),
    MEETING("meeting", "Meeting"),
    OUTDOOR("outdoor", "Outdoor"),
    PAGER("pager", "Pager");

    companion object {
        fun fromId(id: String): S40ProfileId = entries.find { it.id == id } ?: GENERAL
    }
}

enum class S40BootState { OFF, BOOTING, STANDBY, SHUTTING_DOWN, RECOVERY, CRASH_RECOVERY }

enum class S40BootStyle(val id: String, val label: String) {
    CLASSIC_HANDS("classic_hands", "Connecting Hands"),
    PULSE_RINGS("pulse_rings", "Blue Pulse"),
    MINIMAL_LOGO("minimal_logo", "Classic Logo"),
    XPRESS_WAVE("xpress_wave", "Light Wave");

    companion object {
        fun fromId(id: String): S40BootStyle = entries.find { it.id == id } ?: CLASSIC_HANDS
    }
}

enum class S40Language(val code: String, val label: String) {
    EN("en", "English"),
    ES("es", "Español"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    HI("hi", "हिन्दी");

    companion object {
        fun fromCode(code: String): S40Language = entries.find { it.code == code } ?: EN
    }
}

data class S40Strings(
    val menu: String,
    val goTo: String,
    val names: String,
    val options: String,
    val back: String,
    val select: String,
    val ok: String,
    val cancel: String,
    val exit: String,
    val clear: String,
    val messaging: String,
    val contacts: String,
    val callRegister: String,
    val settings: String,
    val gallery: String,
    val files: String,
    val media: String,
    val camera: String,
    val organiser: String,
    val games: String,
    val applications: String,
    val web: String,
    val unlock: String,
    val keypadLocked: String
)

fun stringsFor(lang: S40Language): S40Strings = when (lang) {
    S40Language.EN -> S40Strings(
        "Menu", "Go to", "Names", "Options", "Back", "Select", "OK", "Cancel", "Exit", "Clear",
        "Messaging", "Contacts", "Call register", "Settings", "Gallery", "Files", "Media", "Camera", "Organiser",
        "Games", "Apps", "Internet", "Unlock", "Keypad locked"
    )
    S40Language.ES -> S40Strings(
        "Menú", "Ir a", "Nombres", "Opciones", "Atrás", "Selec.", "OK", "Cancelar", "Salir", "Borrar",
        "Mensajes", "Contactos", "Registro", "Ajustes", "Galería", "Archivos", "Multimedia", "Cámara", "Agenda",
        "Juegos", "Apps", "Internet", "Desbloq.", "Teclado bloq."
    )
    S40Language.FR -> S40Strings(
        "Menu", "Aller à", "Noms", "Options", "Retour", "Sélect.", "OK", "Annuler", "Quitter", "Effacer",
        "Messages", "Contacts", "Journal", "Paramètres", "Galerie", "Fichiers", "Média", "Caméra", "Agenda",
        "Jeux", "Apps", "Internet", "Déverr.", "Clavier verr."
    )
    S40Language.DE -> S40Strings(
        "Menü", "Favoriten", "Namen", "Optionen", "Zurück", "Wählen", "OK", "Abbrechen", "Beenden", "Löschen",
        "Mitteilungen", "Kontakte", "Protokoll", "Einstell.", "Galerie", "Dateien", "Medien", "Kamera", "Organizer",
        "Spiele", "Apps", "Internet", "Freigeben", "Tastensperre"
    )
    S40Language.HI -> S40Strings(
        "मेनू", "जाएं", "नाम", "विकल्प", "पीछे", "चुनें", "ठीक है", "रद्द करें", "बाहर", "साफ़",
        "संदेश", "संपर्क", "कॉल लॉग", "सेटिंग्स", "गैलरी", "फ़ाइलें", "मीडिया", "कैमरा", "आयोजक",
        "गेम्स", "ऐप्स", "इंटरनेट", "अनलॉक", "कीपैड लॉक"
    )
}
