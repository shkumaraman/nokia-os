#include "NokiaInputService.hpp"
#include "../hal/nokia_hal.h"
#include <algorithm>
#include <cctype>
#include <unordered_set>

namespace nokia {

namespace {
std::string normLang(const std::string& raw) {
    std::string out;
    out.reserve(raw.size());
    for (unsigned char c : raw) {
        if (!std::isspace(c)) out.push_back(static_cast<char>(std::tolower(c)));
    }
    return out;
}

std::vector<std::string> splitUtf8Codepoints(const std::string& utf8) {
    std::vector<std::string> cps;
    size_t i = 0;
    while (i < utf8.size()) {
        const unsigned char b = static_cast<unsigned char>(utf8[i]);
        size_t len = 1;
        if ((b & 0xE0u) == 0xC0u) len = 2;
        else if ((b & 0xF0u) == 0xE0u) len = 3;
        else if ((b & 0xF8u) == 0xF0u) len = 4;
        if (i + len > utf8.size()) len = utf8.size() - i;
        cps.push_back(utf8.substr(i, len));
        i += len;
    }
    return cps;
}

std::string baseMultiTap(char keyChar) {
    switch (keyChar) {
        case '1': return ".,?!1-'\"()@/:_";
        case '2': return "abc2";
        case '3': return "def3";
        case '4': return "ghi4";
        case '5': return "jkl5";
        case '6': return "mno6";
        case '7': return "pqrs7";
        case '8': return "tuv8";
        case '9': return "wxyz9";
        case '0': return " 0";
        case '*': return "*+.,";
        case '#': return "#";
        default: return "";
    }
}

const std::vector<std::string>& t9Dictionary() {
    static const std::vector<std::string> kWords = {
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
    };
    return kWords;
}
} // namespace

int32_t NokiaInputService::nextMode(int32_t mode) noexcept {
    switch (mode) {
        case kModeAbcTitle: return kModeAbcLower;
        case kModeAbcLower: return kModeAbcUpper;
        case kModeAbcUpper: return kModeT9Lower;
        case kModeT9Lower: return kModeNumeric;
        default: return kModeAbcTitle;
    }
}

int32_t NokiaInputService::defaultModeForType(int32_t inputType) noexcept {
    switch (inputType) {
        case kTypeNumber:
        case kTypePhone:
        case kTypePin:
        case kTypeDate:
        case kTypeTime:
            return kModeNumeric;
        case kTypePassword:
        case kTypeEmail:
        case kTypeUrl:
            return kModeAbcLower;
        default:
            return kModeAbcTitle;
    }
}

bool NokiaInputService::isNumericOnlyType(int32_t inputType) noexcept {
    return inputType == kTypeNumber ||
        inputType == kTypePhone ||
        inputType == kTypePin ||
        inputType == kTypeDate ||
        inputType == kTypeTime;
}

bool NokiaInputService::isPasswordType(int32_t inputType) noexcept {
    return inputType == kTypePassword || inputType == kTypePin;
}

bool NokiaInputService::allowsModeSwitch(int32_t inputType) noexcept {
    return !isNumericOnlyType(inputType);
}

int32_t NokiaInputService::inputTypeFromHtmlType(const std::string& htmlType) noexcept {
    const std::string t = normLang(htmlType);
    if (t == "number" || t == "numeric" || t == "decimal") return kTypeNumber;
    if (t == "tel" || t == "phone") return kTypePhone;
    if (t == "password") return kTypePassword;
    if (t == "pin" || t == "otp" || t == "one-time-code") return kTypePin;
    if (t == "date") return kTypeDate;
    if (t == "time") return kTypeTime;
    if (t == "email") return kTypeEmail;
    if (t == "url") return kTypeUrl;
    return kTypeText;
}

std::string NokiaInputService::formatDateDigits(const std::string& rawDigits) {
    std::string d;
    d.reserve(8);
    for (unsigned char c : rawDigits) {
        if (c >= '0' && c <= '9' && d.size() < 8) {
            d.push_back(static_cast<char>(c));
        }
    }
    std::string out;
    out.reserve(10);
    for (size_t i = 0; i < d.size(); ++i) {
        if (i == 2 || i == 4) out.push_back('/');
        out.push_back(d[i]);
    }
    return out;
}

std::string NokiaInputService::formatTimeDigits(const std::string& rawDigits) {
    std::string d;
    d.reserve(4);
    for (unsigned char c : rawDigits) {
        if (c >= '0' && c <= '9' && d.size() < 4) {
            d.push_back(static_cast<char>(c));
        }
    }
    if (d.size() > 2) return d.substr(0, 2) + ":" + d.substr(2);
    return d;
}

std::string NokiaInputService::badgeFor(int32_t mode, const std::string& langCode) {
    if (mode == kModeNumeric) return "123";
    const std::string modeBadge = (mode == kModeAbcLower) ? "abc"
        : (mode == kModeAbcUpper) ? "ABC"
        : (mode == kModeT9Lower) ? "T9"
        : "Abc";
    const std::string lang = normLang(langCode);
    if (lang == "hi") return "हि";
    if (lang == "mr") return "मर";
    if (lang == "ne") return "ने";
    if (lang == "sa") return "सं";
    if (lang == "bn") return "বাং";
    if (lang == "as") return "অস";
    if (lang == "mni") return "মৈ";
    if (lang == "pa") return "ਪੰ";
    if (lang == "gu") return "ગુ";
    if (lang == "or") return "ଓଡ଼ି";
    if (lang == "ta") return "த";
    if (lang == "te") return "తె";
    if (lang == "kn") return "ಕ";
    if (lang == "ml") return "മ";
    if (lang == "sat") return "ᱥᱟ";
    if (lang == "ur") return "ارد";
    if (lang == "ks") return "کأ";
    if (lang == "sd") return "سنڌ";
    if (lang == "mai" || lang == "kok" || lang == "doi" || lang == "brx") {
        std::string upper = lang;
        for (char& c : upper) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
        return upper;
    }
    if (lang == "es") return modeBadge + " ES";
    if (lang == "fr") return modeBadge + " FR";
    if (lang == "de") return modeBadge + " DE";
    if (lang != "en" && !lang.empty()) {
        std::string upper = lang;
        for (char& c : upper) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
        return modeBadge + " " + upper;
    }
    return modeBadge;
}

std::string NokiaInputService::wordToT9Digits(const std::string& word) {
    std::string out;
    out.reserve(word.size());
    for (unsigned char ch : word) {
        const char lower = static_cast<char>(std::tolower(ch));
        if (lower >= 'a' && lower <= 'c') out.push_back('2');
        else if (lower >= 'd' && lower <= 'f') out.push_back('3');
        else if (lower >= 'g' && lower <= 'i') out.push_back('4');
        else if (lower >= 'j' && lower <= 'l') out.push_back('5');
        else if (lower >= 'm' && lower <= 'o') out.push_back('6');
        else if (lower >= 'p' && lower <= 's') out.push_back('7');
        else if (lower >= 't' && lower <= 'v') out.push_back('8');
        else if (lower >= 'w' && lower <= 'z') out.push_back('9');
    }
    return out;
}

std::vector<std::string> NokiaInputService::t9Candidates(const std::string& digits) {
    if (digits.empty()) return {};
    std::vector<std::string> exact;
    std::vector<std::string> prefix;
    std::unordered_set<std::string> seenExact;
    for (const auto& w : t9Dictionary()) {
        const std::string d = wordToT9Digits(w);
        if (d == digits) {
            exact.push_back(w);
            seenExact.insert(w);
        }
    }
    for (const auto& w : t9Dictionary()) {
        if (prefix.size() >= 5) break;
        const std::string d = wordToT9Digits(w);
        if (d.rfind(digits, 0) == 0 && seenExact.find(w) == seenExact.end()) {
            prefix.push_back(w);
        }
    }
    exact.insert(exact.end(), prefix.begin(), prefix.end());
    return exact;
}

std::string NokiaInputService::multiTapChars(char keyChar, const std::string& langCode) {
    const std::string lang = normLang(langCode);
    if (lang == "hi" || lang == "mr" || lang == "ne" || lang == "sa" ||
        lang == "mai" || lang == "kok" || lang == "doi" || lang == "brx") {
        switch (keyChar) {
            case '1': return "\xE0\xA4\xBE\xE0\xA4\xBF\xE0\xA5\x80\xE0\xA5\x81\xE0\xA5\x82\xE0\xA5\x87\xE0\xA5\x88\xE0\xA5\x8B\xE0\xA5\x8C\xE0\xA5\x8D\xE0\xA4\x82\xE0\xA4\x81.,?!1";
            case '2': return "\xE0\xA4\x85\xE0\xA4\x86\xE0\xA4\x87\xE0\xA4\x88\xE0\xA4\x89\xE0\xA4\x8A\xE0\xA4\x8F\xE0\xA4\x90" "2";
            case '3': return "\xE0\xA4\x93\xE0\xA4\x94\xE0\xA4\x95\xE0\xA4\x96\xE0\xA4\x97\xE0\xA4\x98\xE0\xA4\x99" "3";
            case '4': return "\xE0\xA4\x9A\xE0\xA4\x9B\xE0\xA4\x9C\xE0\xA4\x9D\xE0\xA4\x9E" "4";
            case '5': return "\xE0\xA4\x9F\xE0\xA4\xA0\xE0\xA4\xA1\xE0\xA4\xA2\xE0\xA4\xA3" "5";
            case '6': return "\xE0\xA4\xA4\xE0\xA4\xA5\xE0\xA4\xA6\xE0\xA4\xA7\xE0\xA4\xA8" "6";
            case '7': return "\xE0\xA4\xAA\xE0\xA4\xAB\xE0\xA4\xAC\xE0\xA4\xAD\xE0\xA4\xAE" "7";
            case '8': return "\xE0\xA4\xAF\xE0\xA4\xB0\xE0\xA4\xB2\xE0\xA4\xB5" "8";
            case '9': return "\xE0\xA4\xB6\xE0\xA4\xB7\xE0\xA4\xB8\xE0\xA4\xB9" "9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "bn" || lang == "as" || lang == "mni") {
        switch (keyChar) {
            case '1': return "ািীুূেৈোৌ্ংঁ়.,?!1";
            case '2': return "অআইঈউঊএঐওঔ2";
            case '3': return "কখগঘঙ3";
            case '4': return "চছজঝঞ4";
            case '5': return "টঠডঢণ5";
            case '6': return "তথদধন6";
            case '7': return "পফবভম7";
            case '8': return (lang == "as") ? "যরলৰৱ8" : "যরলয়ড়ঢ়8";
            case '9': return "শষসহঃ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "pa") {
        switch (keyChar) {
            case '1': return "ਾਿੀੁੂੇੈੋੌ੍ਂੱ਼.,?!1";
            case '2': return "ਅਆਇਈਉਊਏਐਓਔ2";
            case '3': return "ਕਖਗਘਙ3";
            case '4': return "ਚਛਜਝਞ4";
            case '5': return "ਟਠਡਢਣ5";
            case '6': return "ਤਥਦਧਨ6";
            case '7': return "ਪਫਬਭਮ7";
            case '8': return "ਯਰਲਵੜ8";
            case '9': return "ਸਹੲੳ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "gu") {
        switch (keyChar) {
            case '1': return "ાિીુૂેૈોૌ્ંઁ.,?!1";
            case '2': return "અઆઇઈઉઊએઐઓઔ2";
            case '3': return "કખગઘઙ3";
            case '4': return "ચછજઝઞ4";
            case '5': return "ટઠડઢણ5";
            case '6': return "તથદધન6";
            case '7': return "પફબભમ7";
            case '8': return "યરલવળ8";
            case '9': return "શષસહ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "or") {
        switch (keyChar) {
            case '1': return "ାିୀୁୂେୈୋୌ୍ଂଁ଼.,?!1";
            case '2': return "ଅଆଇଈଉଊଏଐଓଔ2";
            case '3': return "କଖଗଘଙ3";
            case '4': return "ଚଛଜଝଞ4";
            case '5': return "ଟଠଡଢଣ5";
            case '6': return "ତଥଦଧନ6";
            case '7': return "ପଫବଭମ7";
            case '8': return "ଯରଲଳଵ8";
            case '9': return "ଶଷସହୟ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "ta") {
        switch (keyChar) {
            case '1': return "ாிீுூெேைொோௌ்ஃ.,?!1";
            case '2': return "அஆஇஈஉஊஎஏஐஒஓஔ2";
            case '3': return "கங3";
            case '4': return "சஞ4";
            case '5': return "டண5";
            case '6': return "தநன6";
            case '7': return "பம7";
            case '8': return "யரறலளழவ8";
            case '9': return "ஜஷஸஹ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "te") {
        switch (keyChar) {
            case '1': return "ాిీుూెేైొోౌ్ం.,?!1";
            case '2': return "అఆఇఈఉఊఎఏఐఒఓఔ2";
            case '3': return "కఖగఘఙ3";
            case '4': return "చఛజఝఞ4";
            case '5': return "టఠడఢణ5";
            case '6': return "తథదధన6";
            case '7': return "పఫబభమ7";
            case '8': return "యరలళవ8";
            case '9': return "శషసహ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "kn") {
        switch (keyChar) {
            case '1': return "ಾಿೀುೂೆೇೈೊೋೌ್ಂ.,?!1";
            case '2': return "ಅಆಇಈಉಊಎಏಐಒಓಔ2";
            case '3': return "ಕಖಗಘಙ3";
            case '4': return "ಚಛಜಝಞ4";
            case '5': return "ಟಠಡಢಣ5";
            case '6': return "ತಥದಧನ6";
            case '7': return "ಪಫಬಭಮ7";
            case '8': return "ಯರಲಳವ8";
            case '9': return "ಶಷಸಹ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "ml") {
        switch (keyChar) {
            case '1': return "ാിീുൂെേൈൊോൗ്ം.,?!1";
            case '2': return "അആഇഈഉഊഎഏഐഒഓഔ2";
            case '3': return "കഖഗഘങ3";
            case '4': return "ചഛജഝഞ4";
            case '5': return "ടഠഡഢണ5";
            case '6': return "തഥദധന6";
            case '7': return "പഫബഭമ7";
            case '8': return "യരറലളഴവ8";
            case '9': return "ശഷസഹ9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "sat") {
        switch (keyChar) {
            case '1': return "ᱸᱹᱺᱻ.,?!1";
            case '2': return "ᱚᱛᱜᱝ2";
            case '3': return "ᱞᱟᱠᱡ3";
            case '4': return "ᱢᱣᱤᱥ4";
            case '5': return "ᱦᱧᱨᱩ5";
            case '6': return "ᱪᱫᱬᱭ6";
            case '7': return "ᱮᱯᱰᱱ7";
            case '8': return "ᱲᱳ8";
            case '9': return "᱐9";
            case '0': return " 0";
            case '*': return "*+.,";
            default: return baseMultiTap(keyChar);
        }
    }
    if (lang == "ur" || lang == "ks" || lang == "sd") {
        switch (keyChar) {
            case '1': return "،۔؟!.,1َُِْٕٔ";
            case '2': return (lang == "sd") ? "اآأبپٻتٹٺٽث2" : "اآأبپتٹث2";
            case '3': return (lang == "sd") ? "جڃچحخدڊڈڌذ3" : "جچحخدڈذ3";
            case '4': return "رڑزژسش4";
            case '5': return "صضطظعغ5";
            case '6': return (lang == "sd") ? "فقکڪگلم6" : "فقکگلم6";
            case '7': return "نںوھہه7";
            case '8': return "یئےئ8";
            case '9': return "ءؤإةك9";
            case '0': return " 0";
            case '*': return "*+،۔";
            default: return baseMultiTap(keyChar);
        }
    }
    std::string extra;
    if (lang == "es") {
        if (keyChar == '2') extra = "\xC3\xA1";
        else if (keyChar == '3') extra = "\xC3\xA9";
        else if (keyChar == '4') extra = "\xC3\xAD";
        else if (keyChar == '6') extra = "\xC3\xB3\xC3\xB1";
        else if (keyChar == '8') extra = "\xC3\xBA\xC3\xBC";
    } else if (lang == "fr") {
        if (keyChar == '2') extra = "\xC3\xA0\xC3\xA2\xC3\xA7";
        else if (keyChar == '3') extra = "\xC3\xA9\xC3\xA8\xC3\xAA\xC3\xAB";
        else if (keyChar == '4') extra = "\xC3\xAE\xC3\xAF";
        else if (keyChar == '6') extra = "\xC3\xB4";
        else if (keyChar == '8') extra = "\xC3\xB9\xC3\xBB\xC3\xBC";
    } else if (lang == "de") {
        if (keyChar == '2') extra = "\xC3\xA4";
        else if (keyChar == '6') extra = "\xC3\xB6";
        else if (keyChar == '7') extra = "\xC3\x9F";
        else if (keyChar == '8') extra = "\xC3\xBC";
    }
    const std::string base = baseMultiTap(keyChar);
    if (extra.empty() || base.empty()) return base;
    return base.substr(0, base.size() - 1) + extra + base.back();
}

std::string NokiaInputService::charForMultiTap(
    char keyChar,
    int32_t tapCount,
    int32_t mode,
    const std::string& langCode
) {
    if (mode == kModeNumeric) {
        if (keyChar >= '0' && keyChar <= '9') return std::string(1, keyChar);
        if (keyChar == '*') return "+";
        if (keyChar == '#') return "#";
        return "";
    }
    const std::string chars = multiTapChars(keyChar, langCode);
    const auto cps = splitUtf8Codepoints(chars);
    if (cps.empty()) return "";
    const size_t idx = (tapCount >= 0 ? static_cast<size_t>(tapCount) : 0u) % cps.size();
    std::string raw = cps[idx];
    const std::string l = normLang(langCode);
    if (l != "en" && l != "es" && l != "fr" && l != "de") return raw;
    if (raw.size() == 1) {
        unsigned char c = static_cast<unsigned char>(raw[0]);
        if (mode == kModeAbcUpper || mode == kModeAbcTitle) {
            raw[0] = static_cast<char>(std::toupper(c));
        } else if (mode == kModeAbcLower) {
            raw[0] = static_cast<char>(std::tolower(c));
        }
    }
    return raw;
}

const std::vector<std::string>& NokiaInputService::emojiPalette() {
    static const std::vector<std::string> kEmojis = {
        "\xF0\x9F\x98\x80", "\xF0\x9F\x98\x81", "\xF0\x9F\x98\x82", "\xF0\x9F\x98\x8A", "\xF0\x9F\x98\x8D",
        "\xF0\x9F\x98\x98", "\xF0\x9F\x98\x89", "\xF0\x9F\x98\x8E", "\xF0\x9F\x98\xA2", "\xF0\x9F\x98\xAD",
        "\xF0\x9F\x98\xA1", "\xF0\x9F\x98\xB1", "\xF0\x9F\x91\x8D", "\xF0\x9F\x91\x8E", "\xF0\x9F\x99\x8F",
        "\xF0\x9F\x91\x8C", "\xF0\x9F\x91\x8F", "\xF0\x9F\x99\x8C", "\xE2\x9D\xA4\xEF\xB8\x8F", "\xF0\x9F\x92\x94",
        "\xF0\x9F\x94\xA5", "\xE2\x9C\xA8",     "\xE2\xAD\x90",     "\xF0\x9F\x8E\x89", "\xE2\x98\x95",
        "\xF0\x9F\x8E\x82", "\xF0\x9F\x8C\xB9", "\xF0\x9F\x8E\xB5", "\xF0\x9F\x93\xB1", "\xE2\x9C\x85"
    };
    return kEmojis;
}

const std::vector<std::string>& NokiaInputService::symbolPalette() {
    static const std::vector<std::string> kSymbols = {
        ".", ",", "?", "!", "'",
        "\"", "-", "(", ")", "@",
        "/", ":", "_", ";", "+",
        "&", "%", "*", "=", "<",
        ">", "\xE2\x82\xB9", "\xC2\xA3", "$", "\xE2\x82\xAC",
        "#", "~", "^", "|", "\\"
    };
    return kSymbols;
}

NokiaInputService::SymbolPickerNavResult NokiaInputService::symbolPickerHandleKey(
    int32_t activeTab,
    bool inTabBar,
    int32_t selectedIndex,
    int32_t keyCode
) noexcept {
    SymbolPickerNavResult res;
    const int32_t safeTab = (activeTab == kSymbolTabSymbol) ? kSymbolTabSymbol : kSymbolTabEmoji;
    const int32_t count = static_cast<int32_t>(
        (safeTab == kSymbolTabSymbol) ? symbolPalette().size() : emojiPalette().size()
    );
    const int32_t safeIdx = (count > 0)
        ? std::max<int32_t>(0, std::min<int32_t>(selectedIndex, count - 1))
        : 0;
    const int32_t cols = kSymbolPickerColumns;

    res.activeTab = safeTab;
    res.inTabBar = inTabBar;
    res.selectedIndex = safeIdx;
    res.action = SymbolPickerAction::NONE;

    if (keyCode == NOKIA_KEY_STAR || keyCode == NOKIA_KEY_SOFT_RIGHT || keyCode == NOKIA_KEY_END) {
        res.action = SymbolPickerAction::CLOSE;
        return res;
    }

    if (inTabBar) {
        switch (keyCode) {
            case NOKIA_KEY_LEFT:
            case NOKIA_KEY_RIGHT:
                res.activeTab = (safeTab == kSymbolTabEmoji) ? kSymbolTabSymbol : kSymbolTabEmoji;
                res.inTabBar = true;
                res.selectedIndex = 0;
                res.action = SymbolPickerAction::UPDATE;
                break;
            case NOKIA_KEY_DOWN:
            case NOKIA_KEY_SELECT:
            case NOKIA_KEY_SOFT_LEFT:
                res.activeTab = safeTab;
                res.inTabBar = false;
                res.selectedIndex = 0;
                res.action = SymbolPickerAction::UPDATE;
                break;
            case NOKIA_KEY_UP:
                res.action = SymbolPickerAction::UPDATE;
                break;
            default:
                break;
        }
        return res;
    }

    if (count <= 0) {
        res.inTabBar = true;
        res.selectedIndex = 0;
        return res;
    }

    switch (keyCode) {
        case NOKIA_KEY_LEFT:
            res.selectedIndex = (safeIdx > 0) ? (safeIdx - 1) : (count - 1);
            res.action = SymbolPickerAction::UPDATE;
            break;
        case NOKIA_KEY_RIGHT:
            res.selectedIndex = (safeIdx + 1 < count) ? (safeIdx + 1) : 0;
            res.action = SymbolPickerAction::UPDATE;
            break;
        case NOKIA_KEY_DOWN:
            if (safeIdx + cols < count) {
                res.selectedIndex = safeIdx + cols;
            } else if ((safeIdx / cols) < ((count - 1) / cols)) {
                res.selectedIndex = count - 1;
            }
            res.action = SymbolPickerAction::UPDATE;
            break;
        case NOKIA_KEY_UP:
            if (safeIdx < cols) {
                res.inTabBar = true;
                res.selectedIndex = 0;
            } else {
                res.selectedIndex = safeIdx - cols;
            }
            res.action = SymbolPickerAction::UPDATE;
            break;
        case NOKIA_KEY_SELECT:
        case NOKIA_KEY_SOFT_LEFT:
            res.action = SymbolPickerAction::INSERT;
            break;
        default:
            break;
    }
    return res;
}

} // namespace nokia
