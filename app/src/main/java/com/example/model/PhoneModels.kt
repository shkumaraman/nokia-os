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
        highlightTop = Color(0xFF6B7889),
        highlightBottom = Color(0xFF3A4452),
        highlightText = Color.White,
        dividerColor = Color(0xFFD3DAE3),
        softkeyBgTop = Color(0xFF39424F),
        softkeyBgBottom = Color(0xFF1A2028),
        softkeyText = Color.White,
        accent = Color(0xFF4B5665),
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

enum class S40Language(
    val code: String,
    val label: String,
    val englishName: String = label,
    val isRtl: Boolean = false,
    val isIndian: Boolean = false
) {
    EN("en", "English", "English", false, false),
    ES("es", "Español", "Spanish", false, false),
    FR("fr", "Français", "French", false, false),
    DE("de", "Deutsch", "German", false, false),
    // 22 Eighth Schedule official languages of India
    AS("as", "অসমীয়া", "Assamese", false, true),
    BN("bn", "বাংলা", "Bengali", false, true),
    BRX("brx", "बर'", "Bodo", false, true),
    DOI("doi", "डोगरी", "Dogri", false, true),
    GU("gu", "ગુજરાતી", "Gujarati", false, true),
    HI("hi", "हिन्दी", "Hindi", false, true),
    KN("kn", "ಕನ್ನಡ", "Kannada", false, true),
    KS("ks", "कॉशुर / كأشُر", "Kashmiri", true, true),
    KOK("kok", "कोंकणी", "Konkani", false, true),
    MAI("mai", "मैथिली", "Maithili", false, true),
    ML("ml", "മലയാളം", "Malayalam", false, true),
    MNI("mni", "মৈতৈলোন্", "Manipuri (Meitei)", false, true),
    MR("mr", "मराठी", "Marathi", false, true),
    NE("ne", "नेपाली", "Nepali", false, true),
    OR("or", "ଓଡ଼ିଆ", "Odia", false, true),
    PA("pa", "ਪੰਜਾਬੀ", "Punjabi", false, true),
    SA("sa", "संस्कृतम्", "Sanskrit", false, true),
    SAT("sat", "ᱥᱟᱱᱛᱟᱲᱤ", "Santali", false, true),
    SD("sd", "सिन्धी / سنڌي", "Sindhi", true, true),
    TA("ta", "தமிழ்", "Tamil", false, true),
    TE("te", "తెలుగు", "Telugu", false, true),
    UR("ur", "اردو", "Urdu", true, true);

    companion object {
        fun fromCode(code: String): S40Language = entries.find { it.code.equals(code, ignoreCase = true) } ?: EN
        val indianLanguages: List<S40Language> get() = entries.filter { it.isIndian }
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
    S40Language.AS -> S40Strings(
        "মেনু", "যাওক", "নাম", "বিকল্প", "পিছলৈ", "বাছক", "ঠিক আছে", "বাতিল", "প্ৰস্থান", "মচক",
        "বাৰ্তা", "সম্পৰ্ক", "কল লগ", "ছেটিংছ", "গেলেৰী", "ফাইল", "মিডিয়া", "কেমেৰা", "অৰ্গেনাইজাৰ",
        "গেম", "এপ্প", "ইণ্টাৰনেট", "আনলক", "কীপেড লক"
    )
    S40Language.BN -> S40Strings(
        "মেনু", "যান", "নাম", "বিকল্প", "পিছনে", "বাছুন", "ঠিক আছে", "বাতিল", "প্রস্থান", "মুছুন",
        "বার্তা", "পরিচিতি", "কল লগ", "সেটিংস", "গ্যালারি", "ফাইল", "মিডিয়া", "ক্যামেরা", "অর্গানাইজার",
        "গেম", "অ্যাপস", "ইন্টারনেট", "আনলক", "কীপ্যাড লক"
    )
    S40Language.BRX -> S40Strings(
        "मेनु", "थां", "मुं", "विकल्प", "उन", "साव", "मोजां", "नेव", "ओंखार", "खोम",
        "खौरां", "सोमोन्दो", "कल लग", "सेटिं", "गेलारी", "फाइल", "मिडिया", "केमेरा", "अर्गेनाइजार",
        "गेम", "एप", "इन्टारनेट", "आनलक", "कीपेड लक"
    )
    S40Language.DOI -> S40Strings(
        "मेनू", "जाओ", "नां", "विकल्प", "पिच्छै", "चुनो", "ठीक ऐ", "रद्द", "बाहर", "साफ",
        "सनेहा", "संपर्क", "काल लाग", "सेटिंग", "गैलरी", "फाइलां", "मीडिया", "कैमरा", "आयोजक",
        "खेडां", "ऐप्स", "इंटरनेट", "खोलो", "कीपैड बंद"
    )
    S40Language.GU -> S40Strings(
        "મેનૂ", "જાઓ", "નામ", "વિકલ્પો", "પાછળ", "પસંદ", "બરાબર", "રદ કરો", "બહાર", "સાફ",
        "સંદેશ", "સંપર્કો", "કૉલ લૉગ", "સેટિંગ્સ", "ગેલેરી", "ફાઇલો", "મીડિયા", "કેમેરા", "ઓર્ગેનાઇઝર",
        "ગેમ્સ", "એપ્સ", "ઇન્ટરનેટ", "અનલૉક", "કીપેડ લૉક"
    )
    S40Language.HI -> S40Strings(
        "मेनू", "जाएं", "नाम", "विकल्प", "पीछे", "चुनें", "ठीक है", "रद्द करें", "बाहर", "साफ़",
        "संदेश", "संपर्क", "कॉल लॉग", "सेटिंग्स", "गैलरी", "फ़ाइलें", "मीडिया", "कैमरा", "आयोजक",
        "गेम्स", "ऐप्स", "इंटरनेट", "अनलॉक", "कीपैड लॉक"
    )
    S40Language.KN -> S40Strings(
        "ಮೆನು", "ಹೋಗಿ", "ಹೆಸರು", "ಆಯ್ಕೆಗಳು", "ಹಿಂದೆ", "ಆಯ್ಕೆ", "ಸರಿ", "ರದ್ದು", "ನಿರ್ಗಮಿಸಿ", "ಅಳಿಸಿ",
        "ಸಂದೇಶ", "ಸಂಪರ್ಕ", "ಕರೆ ಲಾಗ್", "ಸೆಟ್ಟಿಂಗ್ಸ್", "ಗ್ಯಾಲರಿ", "ಫೈಲ್‌ಗಳು", "ಮೀಡಿಯಾ", "ಕ್ಯಾಮೆರಾ", "ಸಂಘಟಕ",
        "ಆಟಗಳು", "ಆ್ಯಪ್‌ಗಳು", "ಇಂಟರ್ನೆಟ್", "ಅನ್‌ಲಾಕ್", "ಕೀಪ್ಯಾಡ್ ಲಾಕ್"
    )
    S40Language.KS -> S40Strings(
        "مینو", "گژھِو", "ناو", "اختیار", "پتہِ", "ژارِو", "ٹھیک", "رد", "نیرِو", "صاف",
        "پیغام", "رابطہ", "کال لاگ", "سیٹنگز", "گیلری", "فائلہٕ", "میڈیا", "کیمرہ", "منظم",
        "گیمز", "ایپس", "انٹرنیٹ", "ان لاک", "کی پیڈ لاک"
    )
    S40Language.KOK -> S40Strings(
        "मेनू", "वचात", "नांवां", "पर्याय", "फाटीं", "निवडात", "बरें", "रद्द", "भायर", "नितळ",
        "संदेश", "संपर्क", "कॉल नोंद", "सेटिंग्ज", "गॅलरी", "फायली", "मीडिया", "कॅमेरा", "आयोजक",
        "खेळ", "अॅप्स", "इंटरनेट", "अनलॉक", "कीपॅड लॉक"
    )
    S40Language.MAI -> S40Strings(
        "मेनू", "जाउ", "नाम", "विकल्प", "पाछू", "चुनू", "ठीक", "रद्द", "बाहर", "साफ",
        "संदेश", "संपर्क", "कॉल लॉग", "सेटिंग्स", "गैलरी", "फाइल", "मीडिया", "कैमरा", "आयोजक",
        "खेल", "ऐप्स", "इंटरनेट", "अनलॉक", "कीपैड लॉक"
    )
    S40Language.ML -> S40Strings(
        "മെനു", "പോകുക", "പേര്", "ഓപ്ഷനുകൾ", "തിരികെ", "തിരഞ്ഞെ.", "ശരി", "റദ്ദാക്കുക", "പുറത്ത്", "മായ്ക്കുക",
        "സന്ദേശം", "ബന്ധങ്ങൾ", "കോൾ ലോഗ്", "സെറ്റിംഗ്സ്", "ഗാലറി", "ഫയലുകൾ", "മീഡിയ", "ക്യാമറ", "ഓർഗനൈസർ",
        "ഗെയിം", "ആപ്പുകൾ", "ഇന്റർനെറ്റ്", "അൺലോക്ക്", "കീപാഡ് ലോക്ക്"
    )
    S40Language.MNI -> S40Strings(
        "মেনু", "চৎলু", "মিং", "অপসন", "তুংদা", "খল্লু", "য়াগনি", "কেন্সেল", "থোক্লু", "মুৎথৎলু",
        "পাউ", "কন্টেক্ট", "কোল লগ", "সেটিংস", "গেলরি", "ফাইল", "মিদিয়া", "কেমেরা", "ওর্গনাইজর",
        "গেম", "এপস", "ইন্তরনেত", "অনলক", "কীপেদ লক"
    )
    S40Language.MR -> S40Strings(
        "मेनू", "जा", "नावे", "पर्याय", "मागे", "निवडा", "ठीक", "रद्द करा", "बाहेर", "पुसा",
        "संदेश", "संपर्क", "कॉल लॉग", "सेटिंग्ज", "गॅलरी", "फायली", "मीडिया", "कॅमेरा", "आयोजक",
        "खेळ", "अॅप्स", "इंटरनेट", "अनलॉक", "कीपॅड लॉक"
    )
    S40Language.NE -> S40Strings(
        "मेनु", "जानुहोस्", "नाम", "विकल्प", "पछाडि", "छान्नुहोस्", "ठीक छ", "रद्द", "बाहिर", "मेटाउनुहोस्",
        "सन्देश", "सम्पर्क", "कल लग", "सेटिङ्स", "ग्यालरी", "फाइल", "मिडिया", "क्यामेरा", "आयोजक",
        "खेलहरू", "एपहरू", "इन्टरनेट", "अनलक", "किप्याड लक"
    )
    S40Language.OR -> S40Strings(
        "ମେନୁ", "ଯାଆନ୍ତୁ", "ନାମ", "ବିକଳ୍ପ", "ପଛକୁ", "ବାଛନ୍ତୁ", "ଠିକ୍", "ବାତିଲ୍", "ବାହାର", "ସଫା",
        "ବାର୍ତ୍ତା", "ସମ୍ପର୍କ", "କଲ୍ ଲଗ୍", "ସେଟିଂସ୍", "ଗ୍ୟାଲେରୀ", "ଫାଇଲ୍", "ମିଡିଆ", "କ୍ୟାମେରା", "ସଂଗଠକ",
        "ଗେମ୍", "ଆପ୍ସ", "ଇଣ୍ଟର୍ନେଟ୍", "ଅନଲକ୍", "କୀପ୍ୟାଡ୍ ଲକ୍"
    )
    S40Language.PA -> S40Strings(
        "ਮੀਨੂ", "ਜਾਓ", "ਨਾਂ", "ਚੋਣਾਂ", "ਪਿੱਛੇ", "ਚੁਣੋ", "ਠੀਕ ਹੈ", "ਰੱਦ ਕਰੋ", "ਬਾਹਰ", "ਸਾਫ਼",
        "ਸੁਨੇਹੇ", "ਸੰਪਰਕ", "ਕਾਲ ਲੌਗ", "ਸੈਟਿੰਗਾਂ", "ਗੈਲਰੀ", "ਫਾਈਲਾਂ", "ਮੀਡੀਆ", "ਕੈਮਰਾ", "ਆਯੋਜਕ",
        "ਖੇਡਾਂ", "ਐਪਾਂ", "ਇੰਟਰਨੈੱਟ", "ਅਨਲਾਕ", "ਕੀਪੈਡ ਲਾਕ"
    )
    S40Language.SA -> S40Strings(
        "मेनू", "गच्छ", "नामानि", "विकल्पाः", "पृष्ठम्", "चिनुत", "समीचीनम्", "निरस्तम्", "बहिः", "मार्जय",
        "सन्देशाः", "सम्पर्काः", "कॉल-लेखा", "विन्यासाः", "चित्रशाला", "सञ्चिकाः", "माध्यमम्", "कैमरा", "आयोजकः",
        "क्रीडाः", "एप्स्", "अन्तर्जालम्", "उद्घाटय", "कुञ्जीबन्धाः"
    )
    S40Language.SAT -> S40Strings(
        "ᱢᱮᱱᱩ", "ᱪᱟᱞᱟᱜ", "ᱧᱩᱛᱩᱢ", "ᱵᱟᱪᱷᱟᱣ", "ᱛᱟᱭᱚᱢ", "ᱵᱟᱪᱷ", "ᱴᱷᱤᱠ", "ᱵᱟᱫᱽ", "ᱵᱟᱦᱨᱮ", "ᱢᱮᱴᱟᱣ",
        "ᱠᱷᱚᱵᱚᱨ", "ᱥᱚᱢᱯᱚᱨᱠ", "ᱠᱚᱞ ᱞᱚᱜᱽ", "ᱥᱮᱴᱤᱝ", "ᱜᱮᱞᱮᱨᱤ", "ᱯᱷᱟᱭᱤᱞ", "ᱢᱤᱰᱤᱭᱟ", "ᱠᱮᱢᱮᱨᱟ", "ᱚᱨᱜᱟᱱᱟᱭᱡᱚᱨ",
        "ᱠᱷᱮᱞ", "ᱮᱯᱥ", "ᱤᱱᱴᱚᱨᱱᱮᱴ", "ᱟᱱᱞᱚᱠ", "ᱠᱤᱯᱮᱰ ᱞᱚᱠ"
    )
    S40Language.SD -> S40Strings(
        "مينيو", "وڃو", "نالا", "اختيار", "پوئتي", "چونڊيو", "ٺيڪ", "رد", "ٻاهر", "صاف",
        "پيغام", "رابطا", "ڪال لاگ", "سيٽنگز", "گيلري", "فائلون", "ميڊيا", "ڪيمرا", "منظم",
        "رانديون", "ايپس", "انٽرنيٽ", "ان لاڪ", "ڪي پيڊ لاڪ"
    )
    S40Language.TA -> S40Strings(
        "மெனு", "செல்க", "பெயர்கள்", "விருப்பங்கள்", "பின்", "தேர்வு", "சரி", "ரத்து", "வெளியே", "அழி",
        "செய்தி", "தொடர்பு", "அழைப்பு பதிவு", "அமைப்புகள்", "கேலரி", "கோப்புகள்", "மீடியா", "கேமரா", "அமைப்பாளர்",
        "விளையாட்டு", "பயன்பாடு", "இணையம்", "திற", "கீபேட் பூட்டு"
    )
    S40Language.TE -> S40Strings(
        "మెను", "వెళ్ళండి", "పేర్లు", "ఎంపికలు", "వెనుకకు", "ఎంచుకోండి", "సరే", "రద్దు", "నిష్క్రమించు", "తుడుచు",
        "సందేశం", "పరిచయాలు", "కాల్ లాగ్", "సెట్టింగ్స్", "గ్యాలరీ", "ఫైళ్ళు", "మీడియా", "కెమెరా", "ఆర్గనైజర్",
        "ఆటలు", "యాప్స్", "ఇంటర్నెట్", "అన్‌లాక్", "కీప్యాడ్ లాక్"
    )
    S40Language.UR -> S40Strings(
        "مینو", "جائیں", "نام", "اختیارات", "واپس", "منتخب", "ٹھیک", "منسوخ", "باہر", "صاف",
        "پیغامات", "رابطے", "کال لاگ", "سیٹنگز", "گیلری", "فائلیں", "میڈیا", "کیمرہ", "آرگنائزر",
        "گیمز", "ایپس", "انٹرنیٹ", "ان لاک", "کی پیڈ لاک"
    )
}
