package com.example.engine

import com.example.data.ContactEntity
import com.example.nativeos.NokiaNativeBridge
import java.text.Normalizer
import java.util.Locale

data class SmsSegmentInfo(
    val parts: Int,
    val remainingInPart: Int,
    val totalChars: Int,
    val septetOrUnitCount: Int,
    val singlePartLimit: Int,
    val multiPartLimit: Int,
    val isUnicode: Boolean
)

/**
 * Classic Nokia Series 40 SMS & MMS encoding, character-support, and size calculator.
 * Encoding, segmentation, MMS sizing, and vCard 2.1 formatting are delegated to the pure C++20
 * Nokia OS core (`NokiaTelephonyService`) via [NokiaNativeBridge].
 * - GSM 7-bit: 160 chars single part, 153 chars/part concatenated (extension chars ^ { } \ [ ~ ] | € cost 2 septets)
 * - UCS-2 Unicode: 70 chars single part, 67 chars/part concatenated
 * - MMS max size cap: 300 KB (authentic S40 OMA MMS 1.2 limit)
 */
object SmsMmsUtils {
    const val MMS_MAX_SIZE_KB = NokiaNativeBridge.MMS_MAX_SIZE_KB
    const val MAX_SMS_CHARS = 918          // 6 concatenated GSM-7 parts (6 * 153)
    const val MAX_SMS_UNICODE_CHARS = 402  // 6 concatenated UCS-2 parts (6 * 67)
    const val MAX_MMS_CHARS = 1000         // Standard Series 40 MMS body limit
    const val MAX_MMS_SUBJECT_CHARS = 64   // Standard Series 40 MMS subject limit
    const val MAX_EMAIL_SUBJECT_CHARS = 100
    const val MAX_EMAIL_BODY_CHARS = 4000
    const val MAX_NOTE_CHARS = 3000        // Classic Nokia Series 40 Notes limit

    fun maxBodyCharsForType(
        type: String,
        sampleText: String = "",
        characterSupport: String = "Full"
    ): Int = when (type.uppercase(Locale.US)) {
        "EMAIL" -> MAX_EMAIL_BODY_CHARS
        "MMS", "AUDIO" -> MAX_MMS_CHARS
        "NOTE", "NOTES" -> MAX_NOTE_CHARS
        else -> {
            val normalized = applyCharacterSupport(sampleText, characterSupport)
            if (normalized.isNotEmpty() && !isGsm7Text(normalized)) MAX_SMS_UNICODE_CHARS else MAX_SMS_CHARS
        }
    }

    fun maxSubjectCharsForType(type: String): Int = when (type.uppercase(Locale.US)) {
        "EMAIL" -> MAX_EMAIL_SUBJECT_CHARS
        else -> MAX_MMS_SUBJECT_CHARS
    }

    private val GSM_BASIC_SET: Set<Char> = buildSet {
        // ASCII printable 0x20..0x7E excluding extension-only chars
        for (c in ' '..'~') {
            if (c !in setOf('^', '{', '}', '\\', '[', '~', ']', '|', '`')) add(c)
        }
        add('\n')
        add('\r')
        addAll(
            listOf(
                '@', '£', '$', '¥', 'è', 'é', 'ù', 'ì', 'ò', 'Ç', 'Ø', 'ø',
                'Å', 'å', 'Δ', '_', 'Φ', 'Γ', 'Λ', 'Ω', 'Π', 'Ψ', 'Σ', 'Θ',
                'Ξ', 'Æ', 'æ', 'ß', 'É', 'Ä', 'Ö', 'Ñ', 'Ü', '§', '¿', 'ä',
                'ö', 'ñ', 'ü', 'à', '¡'
            )
        )
    }

    private val GSM_EXT_SET = setOf('^', '{', '}', '\\', '[', '~', ']', '|', '€')

    fun isGsm7Text(text: String): Boolean = NokiaNativeBridge.telIsGsm7(text)

    fun applyCharacterSupport(text: String, supportMode: String): String {
        if (!supportMode.equals("Reduced", ignoreCase = true)) return text
        if (isGsm7Text(text)) return text
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        val out = StringBuilder(text.length)
        for (ch in normalized) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            when {
                ch in GSM_BASIC_SET || ch in GSM_EXT_SET -> out.append(ch)
                ch == '’' || ch == '‘' -> out.append('\'')
                ch == '“' || ch == '”' -> out.append('"')
                ch == '–' || ch == '—' -> out.append('-')
                ch == '`' -> out.append('\'')
                else -> out.append('?')
            }
        }
        return out.toString()
    }

    fun calculateSmsSegments(rawText: String, characterSupport: String = "Full"): SmsSegmentInfo {
        val text = applyCharacterSupport(rawText, characterSupport)
        val m = NokiaNativeBridge.telSmsSegments(text)
        return SmsSegmentInfo(
            parts = m.parts,
            remainingInPart = m.remainingInPart,
            totalChars = m.totalChars,
            septetOrUnitCount = m.unitCount,
            singlePartLimit = m.singlePartLimit,
            multiPartLimit = m.multiPartLimit,
            isUnicode = m.isUnicode
        )
    }

    fun estimateMmsSizeKb(subject: String, body: String, attachmentSizeKb: Int): Int =
        NokiaNativeBridge.telEstimateMmsKb(subject, body, attachmentSizeKb)

    fun buildVCardPayload(contact: ContactEntity): String =
        NokiaNativeBridge.telBuildVCard(contact.name, contact.phone, contact.phone2, contact.email)

    fun attachmentLabelForMime(mimeType: String, fileName: String): String {
        val lowerMime = mimeType.lowercase(Locale.US)
        val lowerName = fileName.lowercase(Locale.US)
        return when {
            lowerMime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".png") -> "Image"
            lowerMime.startsWith("audio/") || lowerName.endsWith(".amr") || lowerName.endsWith(".mp3") -> "Audio"
            lowerMime.startsWith("video/") || lowerName.endsWith(".3gp") || lowerName.endsWith(".mp4") -> "Video"
            lowerMime.contains("vcard") || lowerName.endsWith(".vcf") -> "Business card"
            else -> "File"
        }
    }
}
